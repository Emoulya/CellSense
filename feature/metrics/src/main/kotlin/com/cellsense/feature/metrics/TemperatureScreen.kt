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
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.DeviceThermostat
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
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.designsystem.components.LabBannerCard
import com.cellsense.core.designsystem.components.LabDetailTopBar
import com.cellsense.core.designsystem.components.LabExpandableNoteCard
import com.cellsense.core.designsystem.components.LabKeyValueRow
import com.cellsense.core.designsystem.components.LabOutlineDivider
import com.cellsense.core.designsystem.components.LabStatColumn
import com.cellsense.core.designsystem.components.LabStatSummaryCard
import com.cellsense.core.designsystem.components.LabSurfaceCard
import com.cellsense.core.designsystem.components.SteppedAreaChart
import com.cellsense.core.designsystem.components.ThermalZoneScaleBar
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.model.ThermalCondition
import com.cellsense.core.model.TimeRange
import com.cellsense.core.ui.format.TelemetryFormatters
import kotlinx.collections.immutable.persistentListOf
import com.cellsense.core.ui.R as UiR

@Composable
fun TemperatureRoute(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TemperatureViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TemperatureScreen(
        state = state,
        onBackClick = onBackClick,
        onSelectRange = viewModel::selectRange,
        modifier = modifier,
    )
}

@Composable
fun TemperatureScreen(
    state: TemperatureUiState,
    onBackClick: () -> Unit,
    onSelectRange: (TimeRange) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    val spacing = CellSenseTheme.spacing
    var scrubIndex by remember(state.selectedRange) { mutableStateOf<Int?>(null) }
    val activeScrub = scrubIndex?.takeIf { it in state.points.indices }
    val displayCelsius = activeScrub?.let { state.points[it].yValue } ?: state.tempCelsius

    val secondaryUnit = if (state.preferredUnit == TemperatureUnit.CELSIUS) {
        TemperatureUnit.FAHRENHEIT
    } else {
        TemperatureUnit.CELSIUS
    }
    val primaryUnitLabel = if (state.preferredUnit == TemperatureUnit.CELSIUS) "°C" else "°F"

    val (safetyText, safetyColor, safetyIcon) = when {
        state.condition == ThermalCondition.OVERHEAT || displayCelsius >= 43f -> Triple(
            stringResource(UiR.string.temp_safe_overheat),
            colors.negative,
            Icons.Filled.Warning,
        )
        displayCelsius > 36f -> Triple(
            stringResource(UiR.string.temp_safe_warm),
            colors.charge,
            Icons.Filled.Warning,
        )
        state.condition == ThermalCondition.COLD || displayCelsius < 15f -> Triple(
            stringResource(UiR.string.temp_safe_cool),
            colors.discharge,
            Icons.Outlined.AcUnit,
        )
        else -> Triple(
            stringResource(UiR.string.temp_safe_within),
            colors.positive,
            Icons.Filled.VerifiedUser,
        )
    }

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
            title = stringResource(UiR.string.temperature_title),
            onBackClick = onBackClick,
            backContentDescription = stringResource(UiR.string.cd_back_home),
        )

        MetricHeroHeader(
            valueText = TelemetryFormatters.formatTemperature(
                celsius = displayCelsius,
                unit = state.preferredUnit,
                includeUnit = false,
            ),
            unitText = primaryUnitLabel,
            valueColor = safetyColor,
            secondaryText = TelemetryFormatters.formatTemperature(
                celsius = displayCelsius,
                unit = secondaryUnit,
                includeUnit = true,
            ),
            isScrubbing = activeScrub != null,
            onResetScrub = { scrubIndex = null },
            leadingIcon = Icons.Outlined.DeviceThermostat,
            leadingIconTint = safetyColor,
        )

        LabBannerCard(
            text = safetyText,
            icon = safetyIcon,
            accentColor = safetyColor,
        )

        // Calibrated 4-zone segmented meter (Cold | Safe 15–35°C | Warm | Overheat)
        val tickLabels = remember(state.preferredUnit) {
            persistentListOf(
                TelemetryFormatters.formatTemperatureCompact(0f, state.preferredUnit),
                TelemetryFormatters.formatTemperatureCompact(15f, state.preferredUnit),
                TelemetryFormatters.formatTemperatureCompact(35f, state.preferredUnit),
                TelemetryFormatters.formatTemperatureCompact(50f, state.preferredUnit),
            )
        }
        ThermalZoneScaleBar(
            tempCelsius = displayCelsius,
            tickLabels = tickLabels,
            accessibilityLabel = TelemetryFormatters.formatTemperature(displayCelsius, state.preferredUnit),
        )

        // Interactive Stepped Area Chart with full Y/X axes
        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = 16.dp,
        ) {
            val midC = (state.yMinC + state.yMaxC) / 2f
            val xLabels = remember(state.selectedRange) {
                MetricChartBuilder.xAxisLabels(state.selectedRange)
            }
            SteppedAreaChart(
                points = state.points,
                yMin = state.yMinC,
                yMax = state.yMaxC,
                yMaxLabel = TelemetryFormatters.formatTemperatureCompact(state.yMaxC, state.preferredUnit),
                yMidLabel = TelemetryFormatters.formatTemperatureCompact(midC, state.preferredUnit),
                yMinLabel = TelemetryFormatters.formatTemperatureCompact(state.yMinC, state.preferredUnit),
                xLabels = xLabels,
                lineColor = safetyColor,
                selectedIndex = activeScrub,
                onPointScrubbed = { scrubIndex = it },
                accessibilityLabel = stringResource(UiR.string.temperature_title),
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
                    value = TelemetryFormatters.formatTemperature(state.avgCelsius, state.preferredUnit),
                ),
                LabStatColumn(
                    label = stringResource(UiR.string.stat_minimum),
                    value = TelemetryFormatters.formatTemperature(state.minCelsius, state.preferredUnit),
                ),
                LabStatColumn(
                    label = stringResource(UiR.string.stat_maximum),
                    value = TelemetryFormatters.formatTemperature(state.maxCelsius, state.preferredUnit),
                ),
            ),
        )

        val conditionText = when (state.condition) {
            ThermalCondition.GOOD -> stringResource(UiR.string.temp_condition_good)
            ThermalCondition.COLD -> stringResource(UiR.string.temp_condition_cold)
            ThermalCondition.OVERHEAT -> stringResource(UiR.string.temp_condition_overheat)
            ThermalCondition.OVER_VOLTAGE -> stringResource(UiR.string.temp_condition_over_voltage)
            ThermalCondition.DEAD -> stringResource(UiR.string.temp_condition_dead)
            ThermalCondition.FAILURE -> stringResource(UiR.string.temp_condition_failure)
            ThermalCondition.UNKNOWN -> stringResource(UiR.string.temp_condition_unknown)
        }
        val safeRangeText = if (state.preferredUnit == TemperatureUnit.FAHRENHEIT) {
            "59 to 95 °F"
        } else {
            "15 to 35 °C"
        }

        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = 0.dp,
        ) {
            LabKeyValueRow(
                label = stringResource(UiR.string.temp_condition),
                value = conditionText,
            )
            LabOutlineDivider()
            LabKeyValueRow(
                label = stringResource(UiR.string.temp_safe_range),
                value = safeRangeText,
            )
            LabOutlineDivider()
            LabKeyValueRow(
                label = stringResource(UiR.string.temp_technology),
                value = state.technology,
            )
        }

        LabExpandableNoteCard(
            title = stringResource(UiR.string.temp_edu_title),
            body = stringResource(UiR.string.temp_edu_body),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14)
@Composable
private fun TemperatureScreenPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
        TemperatureScreen(
            state = TemperatureUiState(
                tempCelsius = 34.6f,
                points = persistentListOf(
                    ChartPoint(0f, 33.4f),
                    ChartPoint(0.25f, 33.8f),
                    ChartPoint(0.5f, 34.2f),
                    ChartPoint(0.75f, 34.5f),
                    ChartPoint(1f, 34.6f),
                ),
                avgCelsius = 34.1f,
                minCelsius = 33.4f,
                maxCelsius = 34.8f,
            ),
            onBackClick = {},
            onSelectRange = {},
        )
    }
}
