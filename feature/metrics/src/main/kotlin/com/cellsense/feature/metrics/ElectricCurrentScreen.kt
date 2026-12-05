package com.cellsense.feature.metrics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.cellsense.core.designsystem.components.LabLineChart
import com.cellsense.core.designsystem.components.LabStatColumn
import com.cellsense.core.designsystem.components.LabStatSummaryCard
import com.cellsense.core.designsystem.components.LabSurfaceCard
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.CurrentDirectionMode
import com.cellsense.core.model.TimeRange
import com.cellsense.core.ui.format.TelemetryFormatters
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlin.math.abs
import kotlin.math.roundToInt
import com.cellsense.core.ui.R as UiR

@Composable
fun ElectricCurrentRoute(
    initialMode: CurrentDirectionMode,
    onBackClick: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ElectricCurrentViewModel = hiltViewModel(
        creationCallback = { factory: ElectricCurrentViewModel.Factory ->
            factory.create(initialMode)
        },
    ),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ElectricCurrentScreen(
        state = state,
        onBackClick = onBackClick,
        onOpenSettings = onOpenSettings,
        onSelectMode = viewModel::selectMode,
        onSelectRange = viewModel::selectRange,
        modifier = modifier,
    )
}

@Composable
fun ElectricCurrentScreen(
    state: ElectricCurrentUiState,
    onBackClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectMode: (CurrentDirectionMode) -> Unit,
    onSelectRange: (TimeRange) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    val spacing = CellSenseTheme.spacing
    val isChargeMode = state.mode == CurrentDirectionMode.CHARGING
    val accent = if (isChargeMode) colors.charge else colors.discharge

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
            title = stringResource(UiR.string.current_title),
            onBackClick = onBackClick,
            backContentDescription = stringResource(UiR.string.cd_back_home),
        )

        // Charging / Discharging Mode Selector
        val modeLabels = mapOf(
            CurrentDirectionMode.CHARGING to stringResource(UiR.string.current_mode_charging),
            CurrentDirectionMode.DISCHARGING to stringResource(UiR.string.current_mode_discharging),
        )
        ExpressiveSegmentedPillRow(
            options = CurrentDirectionMode.entries,
            selectedOption = state.mode,
            onOptionSelected = onSelectMode,
            labelProvider = { modeLabels[it] ?: "" },
        )

        // Hero Current Metric & Quick Settings Icon
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = TelemetryFormatters.formatCurrentMa(state.currentMa, signed = true, includeUnit = false),
                        style = CellSenseTheme.typography.readoutNumeral,
                        color = accent,
                    )
                    Text(
                        text = "mA",
                        style = CellSenseTheme.typography.unit,
                        color = colors.onSurface,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
                Text(
                    text = "${TelemetryFormatters.formatPowerWatts(state.powerWatts)} • ${TelemetryFormatters.formatVoltageMv(state.voltageMv)}",
                    style = CellSenseTheme.typography.body,
                    color = colors.onSurfaceMuted,
                )
            }

            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.size(spacing.touchTarget),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = stringResource(UiR.string.cd_open_settings),
                    tint = colors.onSurface,
                )
            }
        }

        // Line Chart & Legend
        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            showBorder = false,
            contentPadding = 16.dp,
        ) {
            val yLabels = remember(state.yMaxMa) {
                (0..4).map { idx ->
                    val ma = state.yMaxMa - (idx / 4f) * state.yMaxMa
                    "${ma.roundToInt()} mA"
                }.toImmutableList()
            }
            val xLabels = remember(state.selectedRange) {
                MetricChartBuilder.xAxisLabels(state.selectedRange, isTenMinNineStart = false)
            }

            LabLineChart(
                points = state.points,
                yMin = 0f,
                yMax = state.yMaxMa,
                yLabels = yLabels,
                xLabels = xLabels,
                lineColor = accent,
                yAxisPosition = ChartAxisPosition.LEFT,
                areaFillStyle = ChartAreaFillStyle.VERTICAL_GRADIENT,
                endpointBadgeText = TelemetryFormatters.formatCurrentMa(
                    abs(state.currentMa),
                    signed = false,
                    includeUnit = true,
                ),
                chartHeight = 196.dp,
                accessibilityLabel = stringResource(UiR.string.current_legend),
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Text(
                    text = stringResource(UiR.string.current_legend),
                    style = CellSenseTheme.typography.label,
                    color = colors.onSurfaceMuted,
                )
            }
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
                    value = TelemetryFormatters.formatCurrentMa(state.avgMa, signed = false),
                ),
                LabStatColumn(
                    label = stringResource(UiR.string.stat_minimum),
                    value = TelemetryFormatters.formatCurrentMa(state.minMa, signed = false),
                ),
                LabStatColumn(
                    label = stringResource(UiR.string.stat_maximum),
                    value = TelemetryFormatters.formatCurrentMa(state.maxMa, signed = false),
                ),
            ),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0D1B24)
@Composable
private fun ElectricCurrentScreenPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
        ElectricCurrentScreen(
            state = ElectricCurrentUiState(
                mode = CurrentDirectionMode.DISCHARGING,
                currentMa = -680,
                powerWatts = 2.7f,
                voltageMv = 3980,
                points = persistentListOf(
                    ChartPoint(0f, 520f),
                    ChartPoint(0.25f, 1180f),
                    ChartPoint(0.5f, 890f),
                    ChartPoint(0.75f, 940f),
                    ChartPoint(1f, 680f),
                ),
                avgMa = 712,
                minMa = 410,
                maxMa = 1340,
            ),
            onBackClick = {},
            onOpenSettings = {},
            onSelectMode = {},
            onSelectRange = {},
        )
    }
}
