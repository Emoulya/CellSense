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
import androidx.compose.material.icons.filled.BatteryChargingFull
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
import com.cellsense.core.designsystem.components.LabOutlineDivider
import com.cellsense.core.designsystem.components.LabStatColumn
import com.cellsense.core.designsystem.components.LabStatSummaryCard
import com.cellsense.core.designsystem.components.LabSurfaceCard
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.TimeRange
import com.cellsense.core.ui.format.TelemetryFormatters
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlin.math.roundToInt
import com.cellsense.core.ui.R as UiR

@Composable
fun WattageRoute(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: WattageViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    WattageScreen(
        state = state,
        onBackClick = onBackClick,
        onSelectRange = viewModel::selectRange,
        modifier = modifier,
    )
}

@Composable
fun WattageScreen(
    state: WattageUiState,
    onBackClick: () -> Unit,
    onSelectRange: (TimeRange) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    val spacing = CellSenseTheme.spacing
    val accent = if (state.isCharging) colors.charge else colors.discharge
    var scrubIndex by remember(state.selectedRange) { mutableStateOf<Int?>(null) }
    val activeScrub = scrubIndex?.takeIf { it in state.points.indices }
    val displayWatts = activeScrub?.let { state.points[it].yValue } ?: state.powerWatts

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
            title = stringResource(UiR.string.wattage_title),
            onBackClick = onBackClick,
            backContentDescription = stringResource(UiR.string.cd_back_home),
        )

        MetricHeroHeader(
            valueText = TelemetryFormatters.formatPowerWatts(displayWatts, includeUnit = false),
            unitText = "W",
            valueColor = accent,
            secondaryText = "${TelemetryFormatters.formatCurrentMa(state.currentMa)} · ${TelemetryFormatters.formatVoltageMv(state.voltageMv)}",
            isScrubbing = activeScrub != null,
            onResetScrub = { scrubIndex = null },
            leadingIcon = if (state.isCharging) Icons.Filled.BatteryChargingFull else Icons.Filled.Bolt,
            leadingIconTint = accent,
        )

        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = 16.dp,
        ) {
            val yLabels = remember(state.yMaxWatts) {
                (0..4).map { idx ->
                    val w = state.yMaxWatts - (idx / 4f) * state.yMaxWatts
                    "${w.roundToInt()} W"
                }.toImmutableList()
            }
            val xLabels = remember(state.selectedRange) {
                MetricChartBuilder.xAxisLabels(state.selectedRange)
            }

            LabLineChart(
                points = state.points,
                yMin = 0f,
                yMax = state.yMaxWatts,
                yLabels = yLabels,
                xLabels = xLabels,
                lineColor = accent,
                yAxisPosition = ChartAxisPosition.LEFT,
                areaFillStyle = ChartAreaFillStyle.VERTICAL_GRADIENT,
                endpointBadgeText = TelemetryFormatters.formatPowerWatts(displayWatts),
                chartHeight = 196.dp,
                selectedIndex = activeScrub,
                onPointScrubbed = { scrubIndex = it },
                accessibilityLabel = stringResource(UiR.string.wattage_title),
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
                    value = TelemetryFormatters.formatPowerWatts(state.avgWatts),
                ),
                LabStatColumn(
                    label = stringResource(UiR.string.stat_minimum),
                    value = TelemetryFormatters.formatPowerWatts(state.minWatts),
                ),
                LabStatColumn(
                    label = stringResource(UiR.string.stat_maximum),
                    value = TelemetryFormatters.formatPowerWatts(state.maxWatts),
                ),
            ),
        )

        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = 0.dp,
        ) {
            LabKeyValueRow(
                label = stringResource(UiR.string.metric_current),
                value = TelemetryFormatters.formatCurrentMa(state.currentMa),
            )
            LabOutlineDivider()
            LabKeyValueRow(
                label = stringResource(UiR.string.metric_voltage),
                value = TelemetryFormatters.formatVoltageMv(state.voltageMv),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LabExpandableNoteCard(
                title = stringResource(UiR.string.wattage_edu_title),
                body = stringResource(UiR.string.wattage_edu_body),
            )
            LabExpandableNoteCard(
                title = stringResource(UiR.string.wattage_faq_title),
                body = stringResource(UiR.string.wattage_faq_body),
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14)
@Composable
private fun WattageScreenPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
        WattageScreen(
            state = WattageUiState(
                powerWatts = 9.8f,
                currentMa = 2350,
                voltageMv = 4180,
                isCharging = true,
                points = persistentListOf(
                    ChartPoint(0f, 9.0f),
                    ChartPoint(0.3f, 9.6f),
                    ChartPoint(0.6f, 8.8f),
                    ChartPoint(1f, 9.8f),
                ),
                avgWatts = 10.1f,
                minWatts = 9.4f,
                maxWatts = 11.2f,
            ),
            onBackClick = {},
            onSelectRange = {},
        )
    }
}
