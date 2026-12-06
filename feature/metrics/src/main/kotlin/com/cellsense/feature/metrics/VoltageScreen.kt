package com.cellsense.feature.metrics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cellsense.core.designsystem.components.ChartAreaFillStyle
import com.cellsense.core.designsystem.components.ChartAxisPosition
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.designsystem.components.LabDetailTopBar
import com.cellsense.core.designsystem.components.LabExpandableNoteCard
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
import kotlin.math.roundToInt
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
    var scrubIndex by remember(state.selectedRange) { mutableStateOf<Int?>(null) }
    val activeScrub = scrubIndex?.takeIf { it in state.points.indices }
    val displayMv = activeScrub?.let { (state.points[it].yValue * 1000f).roundToInt() } ?: state.voltageMv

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

        MetricHeroHeader(
            valueText = TelemetryFormatters.formatVoltageMv(displayMv).removeSuffix(" mV"),
            unitText = "mV",
            valueColor = colors.onSurface,
            secondaryText = TelemetryFormatters.formatVoltageVWithUnit(displayMv),
            isScrubbing = activeScrub != null,
            onResetScrub = { scrubIndex = null },
            leadingIcon = Icons.Filled.Bolt,
            leadingIconTint = lineColor,
        )

        // Interactive Line Chart Card (consistent LEFT Y-axis)
        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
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
                yAxisPosition = ChartAxisPosition.LEFT,
                areaFillStyle = ChartAreaFillStyle.NONE,
                endpointBadgeText = TelemetryFormatters.formatVoltageVWithUnit(displayMv),
                chartHeight = 196.dp,
                selectedIndex = activeScrub,
                onPointScrubbed = { scrubIndex = it },
                accessibilityLabel = stringResource(UiR.string.voltage_title),
            )
        }

        MetricTimeRangeSelector(
            selectedRange = state.selectedRange,
            onSelectRange = {
                scrubIndex = null
                onSelectRange(it)
            },
        )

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

        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = 0.dp,
        ) {
            LabKeyValueRow(
                label = stringResource(UiR.string.voltage_cell_row),
                value = TelemetryFormatters.formatVoltageMv(state.voltageMv),
            )
        }

        LabExpandableNoteCard(
            title = stringResource(UiR.string.voltage_edu_title),
            body = stringResource(UiR.string.voltage_edu_body),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14)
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
