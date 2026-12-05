package com.cellsense.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Battery5Bar
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.DeviceThermostat
import androidx.compose.material.icons.outlined.ElectricMeter
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.NorthEast
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cellsense.core.designsystem.components.ChartAreaFillStyle
import com.cellsense.core.designsystem.components.ChartAxisPosition
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.designsystem.components.DualAxisProfileChart
import com.cellsense.core.designsystem.components.LabHeaderChip
import com.cellsense.core.designsystem.components.LabIconBadge
import com.cellsense.core.designsystem.components.LabLineChart
import com.cellsense.core.designsystem.components.LabOutlineDivider
import com.cellsense.core.designsystem.components.LabStatusChip
import com.cellsense.core.designsystem.components.LabSurfaceCard
import com.cellsense.core.designsystem.components.SegmentedBatteryGauge
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.BatteryHealthTier
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.CurrentDirectionMode
import com.cellsense.core.model.DrainTier
import com.cellsense.core.model.SpeedTier
import com.cellsense.core.ui.accessibility.sectionHeading
import com.cellsense.core.ui.format.TelemetryFormatters
import kotlinx.collections.immutable.persistentListOf
import kotlin.math.roundToInt
import com.cellsense.core.ui.R as UiR

@Composable
fun HomeRoute(
    onOpenTemperature: () -> Unit,
    onOpenVoltage: () -> Unit,
    onOpenCurrent: (CurrentDirectionMode) -> Unit,
    onOpenWattage: () -> Unit,
    onOpenDischarge: () -> Unit,
    onOpenHealth: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.uiEvent.collect { event ->
            when (event) {
                HomeEvent.OpenTemperature -> onOpenTemperature()
                HomeEvent.OpenVoltage -> onOpenVoltage()
                is HomeEvent.OpenCurrent -> onOpenCurrent(event.mode)
                HomeEvent.OpenWattage -> onOpenWattage()
                HomeEvent.OpenDischarge -> onOpenDischarge()
                HomeEvent.OpenHealth -> onOpenHealth()
            }
        }
    }

    HomeScreen(
        state = state,
        onTemperatureClick = viewModel::onTemperatureClick,
        onVoltageClick = viewModel::onVoltageClick,
        onCurrentClick = viewModel::onCurrentClick,
        onWattageClick = viewModel::onWattageClick,
        onDischargeClick = viewModel::onDischargeClick,
        onHealthClick = viewModel::onHealthClick,
        modifier = modifier,
    )
}

@Composable
fun HomeScreen(
    state: HomeUiState,
    onTemperatureClick: () -> Unit,
    onVoltageClick: () -> Unit,
    onCurrentClick: () -> Unit,
    onWattageClick: () -> Unit,
    onDischargeClick: () -> Unit,
    onHealthClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    val spacing = CellSenseTheme.spacing
    val activeAccent = if (state.isCharging) colors.charge else colors.discharge
    val gaugeFill = if (state.isCharging) colors.chargeFill else colors.discharge

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenMargin)
            .padding(top = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(spacing.sectionGap),
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(UiR.string.app_title),
                style = CellSenseTheme.typography.screenTitle,
                color = colors.onSurface,
                modifier = Modifier.sectionHeading(),
            )
            LabHeaderChip(
                text = TelemetryFormatters.formatTemperature(state.temperatureCelsius, state.temperatureUnit),
                icon = Icons.Outlined.DeviceThermostat,
                onClick = onTemperatureClick,
                accessibilityLabel = stringResource(UiR.string.cd_open_temperature),
            )
        }

        // Hero Section: Level + 20-Segment Gauge + Status Line
        Column(verticalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = state.levelPercent.toString(),
                    style = CellSenseTheme.typography.heroNumeral,
                    color = colors.onSurface,
                )
                Text(
                    text = "%",
                    style = CellSenseTheme.typography.unit,
                    color = colors.onSurfaceMuted,
                    modifier = Modifier.padding(bottom = 14.dp),
                )
            }

            SegmentedBatteryGauge(
                levelPercent = state.levelPercent.toFloat(),
                fillColor = gaugeFill,
                accessibilityLabel = "${state.levelPercent}%",
                isCharging = state.isCharging && !state.isFull,
            )

            val statusText = buildHeroStatusText(state)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = if (state.isCharging) Icons.Filled.Bolt else Icons.Outlined.Battery5Bar,
                    contentDescription = null,
                    tint = activeAccent,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = statusText,
                    style = CellSenseTheme.typography.body,
                    color = activeAccent,
                )
            }
        }

        // Live Electrical Metrics + Rate + Life/Health Cards
        Column(verticalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(UiR.string.home_live_metrics),
                    style = CellSenseTheme.typography.sectionTitle,
                    color = colors.onSurface,
                    modifier = Modifier.sectionHeading(),
                )
                Text(
                    text = stringResource(UiR.string.home_real_time_badge),
                    style = CellSenseTheme.typography.label,
                    color = colors.onSurfaceMuted,
                )
            }

            // 3-Column Electrical Readouts: Voltage, Current, Power
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ElectricalMetricTile(
                    title = stringResource(UiR.string.metric_voltage),
                    value = TelemetryFormatters.formatVoltageV(state.voltageMv),
                    unit = "V",
                    subtitle = stringResource(UiR.string.metric_cell_voltage),
                    icon = Icons.Outlined.ElectricMeter,
                    iconTint = colors.discharge,
                    valueColor = colors.onSurface,
                    onClick = onVoltageClick,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )

                ElectricalMetricTile(
                    title = stringResource(UiR.string.metric_current),
                    value = TelemetryFormatters.formatCurrentMa(state.currentMa, signed = true, includeUnit = false),
                    unit = "mA",
                    subtitle = stringResource(
                        if (state.isCharging) UiR.string.metric_input_current else UiR.string.metric_output_current,
                    ),
                    icon = if (state.isCharging) Icons.Outlined.ArrowDownward else Icons.Outlined.ArrowUpward,
                    iconTint = activeAccent,
                    valueColor = activeAccent,
                    onClick = onCurrentClick,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )

                ElectricalMetricTile(
                    title = stringResource(UiR.string.metric_power),
                    value = TelemetryFormatters.formatPowerWatts(state.powerWatts, includeUnit = false),
                    unit = "W",
                    subtitle = stringResource(
                        if (state.isCharging) UiR.string.metric_live_power else UiR.string.metric_live_draw,
                    ),
                    icon = Icons.Outlined.Bolt,
                    iconTint = colors.positive,
                    valueColor = colors.onSurface,
                    onClick = onWattageClick,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }

            // Rate Card (Charging speed / Discharge rate)
            LabSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 16.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        LabIconBadge(
                            icon = Icons.Outlined.Speed,
                            tint = activeAccent,
                            size = 40.dp,
                            iconSize = 20.dp,
                        )
                        Column {
                            Text(
                                text = stringResource(
                                    if (state.isCharging) UiR.string.home_charging_speed else UiR.string.home_discharge_rate,
                                ),
                                style = CellSenseTheme.typography.sectionTitle,
                                color = colors.onSurface,
                            )
                            Text(
                                text = stringResource(
                                    if (state.isCharging) UiR.string.home_current_charge_rate else UiR.string.home_current_drain_rate,
                                ),
                                style = CellSenseTheme.typography.label,
                                color = colors.onSurfaceMuted,
                            )
                        }
                    }

                    val tierLabel = if (state.isCharging) {
                        when (state.speedTier) {
                            SpeedTier.FAST -> stringResource(UiR.string.speed_fast)
                            SpeedTier.NORMAL -> stringResource(UiR.string.speed_normal)
                            SpeedTier.SLOW -> stringResource(UiR.string.speed_slow)
                        }
                    } else {
                        when (state.drainTier) {
                            DrainTier.STEADY -> stringResource(UiR.string.drain_steady)
                            DrainTier.MODERATE -> stringResource(UiR.string.drain_moderate)
                            DrainTier.HEAVY -> stringResource(UiR.string.drain_heavy)
                        }
                    }
                    LabStatusChip(text = tierLabel, accentColor = activeAccent)
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val rateText = if (state.isCharging) {
                            TelemetryFormatters.formatSignedRate(state.chargeRatePctPerMin)
                        } else {
                            TelemetryFormatters.formatSignedRate(-state.drainRatePctPerHour)
                        }
                        val rateUnit = stringResource(
                            if (state.isCharging) UiR.string.rate_per_min else UiR.string.rate_per_hr,
                        )
                        Text(
                            text = rateText,
                            style = CellSenseTheme.typography.readoutNumeral,
                            color = activeAccent,
                        )
                        Text(
                            text = rateUnit,
                            style = CellSenseTheme.typography.unit,
                            color = colors.onSurfaceMuted,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    Icon(
                        imageVector = if (state.isCharging) Icons.Filled.BatteryChargingFull else Icons.Outlined.Battery5Bar,
                        contentDescription = null,
                        tint = activeAccent.copy(alpha = 0.7f),
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            // 2-Column Cards: Estimated Battery Life & Battery Health
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(spacing.itemGap),
            ) {
                LabSurfaceCard(
                    onClick = onDischargeClick,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentPadding = 16.dp,
                ) {
                    Column(
                        modifier = Modifier.fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            LabIconBadge(
                                icon = Icons.Outlined.HourglassBottom,
                                tint = colors.discharge,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = stringResource(UiR.string.home_estimated_life),
                                    style = CellSenseTheme.typography.label,
                                    color = colors.onSurfaceMuted,
                                )
                                Text(
                                    text = state.estimatedTotalLifeMs?.let {
                                        TelemetryFormatters.formatDurationMillis(it)
                                    } ?: stringResource(UiR.string.not_available),
                                    style = CellSenseTheme.typography.metricNumeral,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                )
                                val screenOnText = state.estimatedScreenOnLeftMs?.let {
                                    stringResource(UiR.string.home_screen_on_est, TelemetryFormatters.formatDurationMillis(it))
                                } ?: stringResource(UiR.string.not_available)
                                Text(
                                    text = screenOnText,
                                    style = CellSenseTheme.typography.label,
                                    color = colors.onSurfaceMuted,
                                )
                            }
                        }

                        Column {
                            Spacer(modifier = Modifier.height(14.dp))
                            LabOutlineDivider()
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(UiR.string.home_based_on_usage),
                                    style = CellSenseTheme.typography.label,
                                    color = colors.onSurfaceMuted,
                                )
                                Icon(
                                    imageVector = Icons.Outlined.NorthEast,
                                    contentDescription = null,
                                    tint = colors.onSurfaceMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }

                LabSurfaceCard(
                    onClick = onHealthClick,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentPadding = 16.dp,
                ) {
                    Column(
                        modifier = Modifier.fillMaxHeight(),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LabIconBadge(
                                    icon = Icons.Outlined.MonitorHeart,
                                    tint = colors.positive,
                                )
                                val healthLabel = when (state.healthTier) {
                                    BatteryHealthTier.GOOD -> stringResource(UiR.string.health_good)
                                    BatteryHealthTier.FAIR -> stringResource(UiR.string.health_fair)
                                    BatteryHealthTier.POOR -> stringResource(UiR.string.health_poor)
                                    BatteryHealthTier.CALIBRATING -> stringResource(UiR.string.health_calibrating)
                                }
                                val healthColor = when (state.healthTier) {
                                    BatteryHealthTier.GOOD, BatteryHealthTier.CALIBRATING -> colors.positive
                                    BatteryHealthTier.FAIR -> colors.charge
                                    BatteryHealthTier.POOR -> colors.negative
                                }
                                LabStatusChip(
                                    text = healthLabel,
                                    accentColor = healthColor,
                                    leadingIcon = Icons.Outlined.Verified,
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = stringResource(UiR.string.home_battery_health),
                                    style = CellSenseTheme.typography.label,
                                    color = colors.onSurfaceMuted,
                                )
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = state.healthPercent.toString(),
                                        style = CellSenseTheme.typography.metricNumeral,
                                        color = colors.onSurface,
                                    )
                                    Text(
                                        text = "%",
                                        style = CellSenseTheme.typography.unit,
                                        color = colors.onSurfaceMuted,
                                        modifier = Modifier.padding(bottom = 3.dp),
                                    )
                                }
                                Text(
                                    text = stringResource(
                                        UiR.string.home_capacity_pair,
                                        TelemetryFormatters.formatCapacityMah(state.estimatedCapMah, includeUnit = false),
                                        TelemetryFormatters.formatCapacityMah(state.designCapMah, includeUnit = true),
                                    ),
                                    style = CellSenseTheme.typography.label,
                                    color = colors.onSurfaceMuted,
                                )
                            }
                        }

                        Column {
                            Spacer(modifier = Modifier.height(14.dp))
                            val fraction = (state.healthPercent / 100f).coerceIn(0.05f, 1f)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CellSenseTheme.shapes.chip)
                                    .background(colors.outline),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fraction)
                                        .fillMaxHeight()
                                        .clip(CellSenseTheme.shapes.chip)
                                        .background(colors.positive),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Chart 1: Charging/Discharge Power by Level
        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            showBorder = false,
            contentPadding = 20.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(
                        if (state.isCharging) UiR.string.home_charging_power_by_level else UiR.string.home_discharge_power_by_level,
                    ),
                    style = CellSenseTheme.typography.sectionTitle,
                    color = colors.onSurface,
                )
                Text(
                    text = if (state.isCharging) "0–100%" else "100–0%",
                    style = CellSenseTheme.typography.label,
                    color = colors.onSurfaceMuted,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            val maxW = state.powerByLevelMaxWatts
            val yLabels = remember(maxW) {
                persistentListOf(
                    "${maxW.roundToInt()}W",
                    "${(maxW / 2f).roundToInt()}W",
                    "0",
                )
            }
            val xLabels = remember(state.isCharging) {
                if (state.isCharging) {
                    persistentListOf("0%", "50%", "100%")
                } else {
                    persistentListOf("100%", "50%", "0%")
                }
            }

            LabLineChart(
                points = state.powerByLevelPoints,
                projectedTail = state.powerByLevelProjectedTail,
                yMin = 0f,
                yMax = maxW,
                yLabels = yLabels,
                xLabels = xLabels,
                lineColor = activeAccent,
                yAxisPosition = ChartAxisPosition.LEFT,
                areaFillStyle = ChartAreaFillStyle.FLAT_12_PERCENT,
                lineWidth = 2.dp,
                dashedGrid = false,
                showVerticalGrid = false,
                showEndpointDot = true,
                markerPointLabel = "${state.levelPercent}%",
                chartHeight = 140.dp,
                accessibilityLabel = stringResource(
                    if (state.isCharging) UiR.string.home_charging_power_by_level else UiR.string.home_discharge_power_by_level,
                ),
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = if (state.isCharging) {
                    stringResource(
                        UiR.string.home_peak_power_footer,
                        TelemetryFormatters.formatPowerWatts(state.peakPowerWatts),
                        state.peakPowerLevelPct,
                    )
                } else {
                    stringResource(
                        UiR.string.home_avg_power_footer,
                        TelemetryFormatters.formatPowerWatts(state.avgPowerWatts),
                        TelemetryFormatters.formatPowerWatts(state.screenOnAvgPowerWatts),
                    )
                },
                style = CellSenseTheme.typography.label,
                color = colors.onSurfaceMuted,
            )
        }

        // Chart 2: Charging / Discharge Profile (Dual Axis)
        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            showBorder = false,
            contentPadding = 20.dp,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            if (state.isCharging) UiR.string.home_charging_profile else UiR.string.home_discharge_profile,
                        ),
                        style = CellSenseTheme.typography.sectionTitle,
                        color = colors.onSurface,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = stringResource(
                                if (state.isCharging) UiR.string.home_legend_charging_speed else UiR.string.home_legend_drain_rate,
                            ),
                            style = CellSenseTheme.typography.label,
                            color = activeAccent,
                        )
                        Text(
                            text = stringResource(UiR.string.home_legend_temperature),
                            style = CellSenseTheme.typography.label,
                            color = colors.onSurfaceMuted,
                        )
                    }
                }
                Text(
                    text = if (state.isCharging) {
                        stringResource(
                            UiR.string.home_charging_profile_sub,
                            TelemetryFormatters.formatTemperature(state.profilePeakTempC, state.temperatureUnit),
                            state.profilePeakTempLevelPct,
                        )
                    } else {
                        stringResource(
                            UiR.string.home_discharge_profile_sub,
                            TelemetryFormatters.formatTemperature(state.temperatureCelsius, state.temperatureUnit),
                        )
                    },
                    style = CellSenseTheme.typography.label,
                    color = colors.onSurfaceMuted,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            val maxProfileW = state.profilePowerMaxWatts
            val leftLabels = remember(maxProfileW) {
                persistentListOf("${maxProfileW.roundToInt()}W", "0W")
            }
            val rightLabels = remember(state.profileTempMaxC, state.profileTempMinC, state.temperatureUnit) {
                persistentListOf(
                    TelemetryFormatters.formatTemperatureCompact(state.profileTempMaxC, state.temperatureUnit),
                    TelemetryFormatters.formatTemperatureCompact(state.profileTempMinC, state.temperatureUnit),
                )
            }
            val stageLabels = if (state.isCharging) {
                persistentListOf(
                    stringResource(UiR.string.stage_fast),
                    stringResource(UiR.string.stage_taper),
                    stringResource(UiR.string.stage_trickle),
                )
            } else {
                persistentListOf(
                    stringResource(UiR.string.stage_active),
                    stringResource(UiR.string.stage_mixed),
                    stringResource(UiR.string.stage_standby),
                )
            }
            val nowLabel = stringResource(UiR.string.now_label)
            val profileXLabels = remember(state.profileStartTimeLabel, state.profileMidTimeLabel, nowLabel) {
                if (state.profileMidTimeLabel.isNotBlank()) {
                    persistentListOf(state.profileStartTimeLabel, state.profileMidTimeLabel, nowLabel)
                } else {
                    persistentListOf(state.profileStartTimeLabel, nowLabel)
                }
            }

            DualAxisProfileChart(
                primaryPoints = state.profilePowerPoints,
                secondaryPoints = state.profileTempPoints,
                primaryMin = 0f,
                primaryMax = maxProfileW,
                secondaryMin = state.profileTempMinC,
                secondaryMax = state.profileTempMaxC,
                leftAxisLabels = leftLabels,
                rightAxisLabels = rightLabels,
                stageLabels = stageLabels,
                xLabels = profileXLabels,
                accentColor = activeAccent,
                accessibilityLabel = stringResource(
                    if (state.isCharging) UiR.string.home_charging_profile else UiR.string.home_discharge_profile,
                ),
            )

            Spacer(modifier = Modifier.height(8.dp))

            val durationText = TelemetryFormatters.formatDurationMillis(state.profileDurationMs)
            Text(
                text = if (state.isCharging) {
                    stringResource(
                        UiR.string.home_charging_footer,
                        state.profileStartTimeLabel,
                        durationText,
                        TelemetryFormatters.formatPowerWatts(state.profileAvgWatts),
                    )
                } else {
                    stringResource(
                        UiR.string.home_discharge_footer,
                        state.profileStartTimeLabel,
                        durationText,
                        state.profileLevelDeltaPct,
                    )
                },
                style = CellSenseTheme.typography.label,
                color = colors.onSurfaceMuted,
            )
        }
    }
}

@Composable
private fun ElectricalMetricTile(
    title: String,
    value: String,
    unit: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    valueColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    LabSurfaceCard(
        onClick = onClick,
        modifier = modifier,
        contentPadding = 12.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LabIconBadge(icon = icon, tint = iconTint)
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = CellSenseTheme.typography.label,
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = value,
                        style = CellSenseTheme.typography.metricNumeral.copy(
                            fontSize = 21.sp,
                            lineHeight = 25.sp,
                        ),
                        color = valueColor,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Text(
                        text = unit,
                        style = CellSenseTheme.typography.unit.copy(fontSize = 12.sp),
                        color = colors.onSurfaceMuted,
                        modifier = Modifier.padding(bottom = 2.dp),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                Text(
                    text = subtitle,
                    style = CellSenseTheme.typography.label.copy(fontSize = 11.sp),
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun buildHeroStatusText(state: HomeUiState): String = when {
    state.isFull -> stringResource(UiR.string.home_full_charged)
    state.isCharging && state.timeToFullMs != null -> stringResource(
        UiR.string.home_charging_full_in,
        TelemetryFormatters.formatDurationMillis(state.timeToFullMs),
    )
    state.isCharging -> stringResource(UiR.string.home_charging_active)
    state.status == ChargeStatus.NOT_CHARGING -> stringResource(UiR.string.home_not_charging)
    state.estimatedTotalLifeMs != null -> stringResource(
        UiR.string.home_discharging_left,
        TelemetryFormatters.formatDurationMillis(state.estimatedTotalLifeMs),
    )
    else -> stringResource(UiR.string.home_discharging_active)
}

@Preview(showBackground = true, backgroundColor = 0xFF0D1B24)
@Composable
private fun HomeScreenChargingPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
        HomeScreen(
            state = HomeUiState(
                isLoading = false,
                levelPercent = 72,
                status = ChargeStatus.CHARGING,
                isCharging = true,
                temperatureCelsius = 34.6f,
                voltageMv = 4180,
                currentMa = 2350,
                powerWatts = 9.8f,
                chargeRatePctPerMin = 0.8f,
                timeToFullMs = 35 * 60_000L,
                estimatedTotalLifeMs = 30 * 3_600_000L,
                estimatedScreenOnLeftMs = 460 * 60_000L,
                healthPercent = 91,
                healthTier = BatteryHealthTier.GOOD,
                estimatedCapMah = 4550,
                designCapMah = 5000,
                powerByLevelPoints = persistentListOf(
                    ChartPoint(0f, 11f),
                    ChartPoint(0.35f, 18.2f),
                    ChartPoint(0.72f, 9.8f),
                ),
                powerByLevelProjectedTail = persistentListOf(
                    ChartPoint(0.72f, 9.8f),
                    ChartPoint(1f, 1.5f),
                ),
                peakPowerWatts = 18.2f,
                peakPowerLevelPct = 35,
                profilePowerPoints = persistentListOf(
                    ChartPoint(0f, 12f),
                    ChartPoint(0.35f, 18.2f),
                    ChartPoint(1f, 9.8f),
                ),
                profileTempPoints = persistentListOf(
                    ChartPoint(0f, 29f),
                    ChartPoint(0.35f, 38.4f),
                    ChartPoint(1f, 34.6f),
                ),
                profilePeakTempC = 38.4f,
                profilePeakTempLevelPct = 35,
                profileStartTimeLabel = "21:42",
                profileMidTimeLabel = "+25 min",
                profileDurationMs = 48 * 60_000L,
                profileAvgWatts = 11.4f,
            ),
            onTemperatureClick = {},
            onVoltageClick = {},
            onCurrentClick = {},
            onWattageClick = {},
            onDischargeClick = {},
            onHealthClick = {},
        )
    }
}
