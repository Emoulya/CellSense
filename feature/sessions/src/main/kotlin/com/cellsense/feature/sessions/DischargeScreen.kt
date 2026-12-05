package com.cellsense.feature.sessions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Battery5Bar
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cellsense.core.designsystem.components.ChartAreaFillStyle
import com.cellsense.core.designsystem.components.ChartAxisPosition
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.designsystem.components.LabBannerCard
import com.cellsense.core.designsystem.components.LabDetailTopBar
import com.cellsense.core.designsystem.components.LabKeyValueRow
import com.cellsense.core.designsystem.components.LabLineChart
import com.cellsense.core.designsystem.components.LabOutlineDivider
import com.cellsense.core.designsystem.components.LabSurfaceCard
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.ui.accessibility.sectionHeading
import com.cellsense.core.ui.format.TelemetryFormatters
import kotlinx.collections.immutable.persistentListOf
import java.util.Locale
import com.cellsense.core.ui.R as UiR

@Composable
fun DischargeRoute(
    sessionId: Long?,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DischargeViewModel = hiltViewModel<DischargeViewModel, DischargeViewModel.Factory> { factory ->
        factory.create(sessionId)
    },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    DischargeScreen(
        state = state,
        onBackClick = onBackClick,
        modifier = modifier,
    )
}

@Composable
fun DischargeScreen(
    state: DischargeUiState,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .verticalScroll(scrollState)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        LabDetailTopBar(
            title = stringResource(UiR.string.discharge_title),
            onBackClick = onBackClick,
            backContentDescription = stringResource(UiR.string.cd_back_home),
        )

        if (!state.hasSession) {
            LabBannerCard(
                text = stringResource(UiR.string.discharge_no_session),
                icon = Icons.Outlined.Battery5Bar,
                accentColor = colors.discharge,
                isMultiline = true,
            )
            return@Column
        }

        // Session time & duration header
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val endLabel = if (state.isOngoing) {
                stringResource(UiR.string.discharge_ongoing)
            } else {
                state.endTimeLabel
            }
            Text(
                text = "${state.startDateLabel} · ${state.startTimeLabel} → $endLabel",
                style = CellSenseTheme.typography.sectionTitle,
                color = colors.onSurface,
            )
            Text(
                text = "${TelemetryFormatters.formatDurationMillis(state.durationMs)} · −${state.droppedPct}%",
                style = CellSenseTheme.typography.label,
                color = colors.onSurfaceMuted,
            )
        }

        // Summary Card (4 rows)
        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            showBorder = false,
            contentPadding = 0.dp,
        ) {
            LabKeyValueRow(
                label = stringResource(UiR.string.discharge_used),
                value = stringResource(
                    UiR.string.discharge_used_pair,
                    state.droppedPct,
                    TelemetryFormatters.formatCapacityMah(state.usedMah),
                ),
            )
            LabOutlineDivider()
            LabKeyValueRow(
                label = stringResource(UiR.string.discharge_drain_rate),
                value = stringResource(
                    UiR.string.discharge_rate_pair,
                    String.format(Locale.US, "%.1f", state.avgDrainPctPerHr),
                    TelemetryFormatters.formatCurrentMa(state.avgDrainMa, signed = false),
                ),
            )
            LabOutlineDivider()
            LabKeyValueRow(
                label = stringResource(UiR.string.discharge_max_temp),
                value = TelemetryFormatters.formatTemperature(state.maxTempCelsius, state.tempUnit),
            )
            LabOutlineDivider()
            LabKeyValueRow(
                label = stringResource(UiR.string.discharge_avg_temp),
                value = TelemetryFormatters.formatTemperature(state.avgTempCelsius, state.tempUnit),
            )
        }

        // Screen On Card
        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            showBorder = false,
            contentPadding = 0.dp,
        ) {
            LabKeyValueRow(
                label = stringResource(UiR.string.discharge_screen_on),
                value = TelemetryFormatters.formatDurationMillis(state.screenOnDurationMs),
                isTitleRow = true,
            )
            LabOutlineDivider()
            LabKeyValueRow(
                label = stringResource(UiR.string.discharge_used),
                value = stringResource(
                    UiR.string.discharge_used_pair,
                    state.screenOnDropPct,
                    TelemetryFormatters.formatCapacityMah(state.screenOnUsedMah),
                ),
            )
            LabOutlineDivider()
            LabKeyValueRow(
                label = stringResource(UiR.string.discharge_drain_rate),
                value = stringResource(
                    UiR.string.discharge_rate_pair,
                    String.format(Locale.US, "%.1f", state.screenOnPctPerHr),
                    TelemetryFormatters.formatCurrentMa(state.screenOnMa, signed = false),
                ),
            )
        }

        // Screen Off Card
        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            showBorder = false,
            contentPadding = 0.dp,
        ) {
            LabKeyValueRow(
                label = stringResource(UiR.string.discharge_screen_off),
                value = TelemetryFormatters.formatDurationMillis(state.screenOffDurationMs),
                isTitleRow = true,
            )
            LabOutlineDivider()
            LabKeyValueRow(
                label = stringResource(UiR.string.discharge_used),
                value = stringResource(
                    UiR.string.discharge_used_pair,
                    state.screenOffDropPct,
                    TelemetryFormatters.formatCapacityMah(state.screenOffUsedMah),
                ),
            )
            LabOutlineDivider()
            LabKeyValueRow(
                label = stringResource(UiR.string.discharge_drain_rate),
                value = stringResource(
                    UiR.string.discharge_rate_pair,
                    String.format(Locale.US, "%.1f", state.screenOffPctPerHr),
                    TelemetryFormatters.formatCurrentMa(state.screenOffMa, signed = false),
                ),
            )
        }

        // Battery Level Chart Card
        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            showBorder = false,
            contentPadding = 16.dp,
        ) {
            Text(
                text = stringResource(UiR.string.discharge_battery_level),
                style = CellSenseTheme.typography.sectionTitle,
                color = colors.onSurface,
                modifier = Modifier.sectionHeading(),
            )
            Spacer(modifier = Modifier.height(10.dp))
            LabLineChart(
                points = state.levelPoints,
                yMin = state.levelYMin,
                yMax = state.levelYMax,
                yLabels = state.levelYLabels,
                xLabels = persistentListOf("0", state.xAxisEndLabel),
                lineColor = colors.positive,
                yAxisPosition = ChartAxisPosition.LEFT,
                areaFillStyle = ChartAreaFillStyle.VERTICAL_GRADIENT,
                accessibilityLabel = stringResource(UiR.string.discharge_battery_level),
                dashedGrid = false,
                smoothCurve = true,
                lineWidth = 2.5.dp,
                chartHeight = 148.dp,
            )
        }

        // Temperature Chart Card
        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            showBorder = false,
            contentPadding = 16.dp,
        ) {
            Text(
                text = stringResource(UiR.string.temperature_title),
                style = CellSenseTheme.typography.sectionTitle,
                color = colors.onSurface,
                modifier = Modifier.sectionHeading(),
            )
            Spacer(modifier = Modifier.height(10.dp))
            LabLineChart(
                points = state.tempPoints,
                yMin = state.tempYMin,
                yMax = state.tempYMax,
                yLabels = state.tempYLabels,
                xLabels = persistentListOf("0", state.xAxisEndLabel),
                lineColor = colors.discharge,
                yAxisPosition = ChartAxisPosition.LEFT,
                areaFillStyle = ChartAreaFillStyle.VERTICAL_GRADIENT,
                accessibilityLabel = stringResource(UiR.string.temperature_title),
                dashedGrid = false,
                smoothCurve = true,
                lineWidth = 2.5.dp,
                chartHeight = 136.dp,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0D1B24)
@Composable
private fun DischargeScreenPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
        DischargeScreen(
            state = DischargeUiState(
                hasSession = true,
                startDateLabel = "Dec 4",
                startTimeLabel = "18:36",
                endTimeLabel = "20:47",
                durationMs = 130 * 60_000L,
                droppedPct = 14,
                usedMah = 640,
                avgDrainPctPerHr = 6.5f,
                avgDrainMa = 295,
                maxTempCelsius = 36.2f,
                avgTempCelsius = 34.4f,
                screenOnDurationMs = 84 * 60_000L,
                screenOnDropPct = 12,
                screenOnUsedMah = 548,
                screenOnPctPerHr = 8.6f,
                screenOnMa = 391,
                screenOffDurationMs = 46 * 60_000L,
                screenOffDropPct = 2,
                screenOffUsedMah = 92,
                screenOffPctPerHr = 2.6f,
                screenOffMa = 120,
                levelPoints = persistentListOf(
                    ChartPoint(0f, 75f),
                    ChartPoint(0.4f, 70f),
                    ChartPoint(0.75f, 65f),
                    ChartPoint(1f, 61f),
                ),
                levelYMin = 60f,
                levelYMax = 75f,
                levelYLabels = persistentListOf("75%", "70%", "65%", "60%"),
                tempPoints = persistentListOf(
                    ChartPoint(0f, 34.4f),
                    ChartPoint(0.35f, 35.8f),
                    ChartPoint(0.75f, 34.8f),
                    ChartPoint(1f, 35.1f),
                ),
                tempYMin = 34f,
                tempYMax = 36f,
                tempYLabels = persistentListOf("36 °C", "34 °C"),
                xAxisEndLabel = "2 h 10 m",
            ),
            onBackClick = {},
        )
    }
}
