package com.cellsense.feature.sessions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cellsense.core.designsystem.components.ChartAreaFillStyle
import com.cellsense.core.designsystem.components.ChartAxisPosition
import com.cellsense.core.designsystem.components.LabBannerCard
import com.cellsense.core.designsystem.components.LabDetailTopBar
import com.cellsense.core.designsystem.components.LabEducationalCard
import com.cellsense.core.designsystem.components.LabKeyValueRow
import com.cellsense.core.designsystem.components.LabLineChart
import com.cellsense.core.designsystem.components.LabOutlineDivider
import com.cellsense.core.designsystem.components.LabSurfaceCard
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.BatteryHealthTier
import com.cellsense.core.model.ThermalCondition
import com.cellsense.core.ui.accessibility.sectionHeading
import com.cellsense.core.ui.format.TelemetryFormatters
import kotlinx.collections.immutable.persistentListOf
import com.cellsense.core.ui.R as UiR

@Composable
fun HealthRoute(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HealthViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    HealthScreen(
        state = state,
        onBackClick = onBackClick,
        modifier = modifier,
    )
}

@Composable
fun HealthScreen(
    state: HealthUiState,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    val scrollState = rememberScrollState()

    val heroAccent = when (state.tier) {
        BatteryHealthTier.POOR -> colors.negative
        else -> colors.charge
    }

    val tierLabel = when (state.tier) {
        BatteryHealthTier.GOOD -> stringResource(UiR.string.health_good)
        BatteryHealthTier.FAIR -> stringResource(UiR.string.health_fair)
        BatteryHealthTier.POOR -> stringResource(UiR.string.health_poor)
        BatteryHealthTier.CALIBRATING -> stringResource(UiR.string.health_calibrating)
    }

    val conditionLabel = when (state.reportedCondition) {
        ThermalCondition.GOOD -> stringResource(UiR.string.temp_condition_good)
        ThermalCondition.COLD -> stringResource(UiR.string.temp_condition_cold)
        ThermalCondition.OVERHEAT -> stringResource(UiR.string.temp_condition_overheat)
        ThermalCondition.OVER_VOLTAGE -> stringResource(UiR.string.temp_condition_over_voltage)
        ThermalCondition.DEAD -> stringResource(UiR.string.temp_condition_dead)
        ThermalCondition.FAILURE -> stringResource(UiR.string.temp_condition_failure)
        ThermalCondition.UNKNOWN -> stringResource(UiR.string.temp_condition_unknown)
    }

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
            title = stringResource(UiR.string.health_title),
            onBackClick = onBackClick,
            backContentDescription = stringResource(UiR.string.cd_back_home),
        )

        // Hero Health %
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = null,
                    tint = heroAccent,
                    modifier = Modifier.size(20.dp),
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = state.healthPercent.toString(),
                        style = CellSenseTheme.typography.readoutNumeral,
                        color = heroAccent,
                    )
                    Text(
                        text = "%",
                        style = CellSenseTheme.typography.unit,
                        color = colors.onSurface,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )
                }
            }
            Text(
                text = tierLabel,
                style = CellSenseTheme.typography.body,
                color = colors.onSurfaceMuted,
                modifier = Modifier.padding(start = 28.dp),
            )
        }

        // Honest Local Coulomb Provenance Banner
        LabBannerCard(
            text = if (state.validSessionCount > 0) {
                stringResource(UiR.string.health_banner_sessions, state.validSessionCount)
            } else {
                stringResource(UiR.string.health_banner_initial)
            },
            icon = Icons.Filled.VerifiedUser,
            accentColor = colors.charge,
            isMultiline = true,
        )

        // 6-Row Capacity & Cycle Detail Card + Note
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LabSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                showBorder = false,
                contentPadding = 0.dp,
            ) {
                LabKeyValueRow(
                    label = stringResource(UiR.string.health_estimated_cap),
                    value = TelemetryFormatters.formatCapacityMah(state.estimatedCapacityMah),
                )
                LabOutlineDivider()
                LabKeyValueRow(
                    label = stringResource(UiR.string.health_design_cap),
                    value = TelemetryFormatters.formatCapacityMah(state.designCapacityMah),
                )
                LabOutlineDivider()
                LabKeyValueRow(
                    label = stringResource(UiR.string.health_charge_cycles),
                    value = state.chargeCycles.toString(),
                )
                LabOutlineDivider()
                LabKeyValueRow(
                    label = stringResource(UiR.string.health_measured_at),
                    value = "${state.measuredAtPct}%",
                )
                LabOutlineDivider()
                LabKeyValueRow(
                    label = stringResource(UiR.string.health_last_measured),
                    value = state.lastMeasuredLabel ?: stringResource(UiR.string.not_available),
                )
                LabOutlineDivider()
                LabKeyValueRow(
                    label = stringResource(UiR.string.health_reported_status),
                    value = conditionLabel,
                )
            }

            Text(
                text = stringResource(UiR.string.health_calibration_note),
                style = CellSenseTheme.typography.label,
                color = colors.onSurfaceMuted,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        // Battery Health Over Time
        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            showBorder = false,
            contentPadding = 16.dp,
        ) {
            Text(
                text = stringResource(UiR.string.health_over_time_title),
                style = CellSenseTheme.typography.sectionTitle,
                color = colors.onSurface,
                modifier = Modifier.sectionHeading(),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(UiR.string.health_over_time_body),
                style = CellSenseTheme.typography.body,
                color = colors.onSurfaceMuted,
            )
            if (state.trendPoints.size >= 2) {
                Spacer(modifier = Modifier.height(12.dp))
                LabLineChart(
                    points = state.trendPoints,
                    yMin = state.trendYMin,
                    yMax = state.trendYMax,
                    yLabels = state.trendYLabels,
                    xLabels = state.trendXLabels,
                    lineColor = colors.charge,
                    yAxisPosition = ChartAxisPosition.LEFT,
                    areaFillStyle = ChartAreaFillStyle.VERTICAL_GRADIENT,
                    accessibilityLabel = stringResource(UiR.string.health_over_time_title),
                    chartHeight = 132.dp,
                )
            }
        }

        LabEducationalCard(body = stringResource(UiR.string.health_edu_body))

        LabEducationalCard(
            title = stringResource(UiR.string.health_faq_title),
            body = stringResource(UiR.string.health_faq_body),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0D1B24)
@Composable
private fun HealthScreenPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
        HealthScreen(
            state = HealthUiState(
                healthPercent = 91,
                tier = BatteryHealthTier.GOOD,
                estimatedCapacityMah = 4_550,
                designCapacityMah = 5_000,
                chargeCycles = 184,
                measuredAtPct = 100,
                lastMeasuredLabel = "4 Dec, 22:10",
                reportedCondition = ThermalCondition.GOOD,
                validSessionCount = 6,
            ),
            onBackClick = {},
        )
    }
}
