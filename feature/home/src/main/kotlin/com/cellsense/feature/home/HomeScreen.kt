package com.cellsense.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import com.cellsense.core.designsystem.icons.CellSenseIcons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cellsense.core.designsystem.components.ChartAreaFillStyle
import com.cellsense.core.designsystem.components.ChartAxisPosition
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.designsystem.components.DualAxisProfileChart
import com.cellsense.core.designsystem.components.LabHeaderChip
import com.cellsense.core.designsystem.components.LabLineChart
import com.cellsense.core.designsystem.components.LabOutlineDivider
import com.cellsense.core.designsystem.components.LabStatColumn
import com.cellsense.core.designsystem.components.LabStatSummaryCard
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
import com.cellsense.core.ui.system.SystemPermissionNavigator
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
    isVisible: Boolean = true,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshBatteryOptimizationStatus()
    }

    LaunchedEffect(isVisible) {
        if (isVisible) {
            viewModel.refreshBatteryOptimizationStatus()
        }
    }

    HomeScreen(
        state = state,
        onTemperatureClick = onOpenTemperature,
        onVoltageClick = onOpenVoltage,
        onCurrentClick = {
            onOpenCurrent(
                if (state.isCharging) CurrentDirectionMode.CHARGING else CurrentDirectionMode.DISCHARGING,
            )
        },
        onWattageClick = onOpenWattage,
        onDischargeClick = onOpenDischarge,
        onHealthClick = onOpenHealth,
        onConfigureBatteryOptimizationClick = {
            SystemPermissionNavigator.openBatteryOptimizationSettings(
                context = context,
                currentlyIgnoring = state.isIgnoringBatteryOptimizations,
            )
        },
        onDismissBatteryOptimizationAlert = viewModel::dismissBatteryOptimizationAlert,
        isVisible = isVisible,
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
    onConfigureBatteryOptimizationClick: () -> Unit = {},
    onDismissBatteryOptimizationAlert: () -> Unit = {},
    isVisible: Boolean = true,
) {
    val colors = CellSenseTheme.colors
    val spacing = CellSenseTheme.spacing
    val activeAccent = if (state.isCharging) colors.charge else colors.discharge
    val heroAccent = when {
        state.isFull -> colors.positive
        state.isCharging -> colors.charge
        else -> colors.discharge
    }
    val heroGaugeFill = when {
        state.isFull -> colors.positive
        state.isCharging -> colors.chargeFill
        else -> colors.discharge
    }
    val thermalStatusColor = when {
        state.temperatureCelsius >= 42f -> colors.negative
        state.temperatureCelsius > 35f -> colors.charge
        else -> colors.positive
    }

    var scrubLevelIndex by remember(state.isCharging) { mutableStateOf<Int?>(null) }
    var scrubProfileIndex by remember(state.isCharging) { mutableStateOf<Int?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenMargin)
            .padding(top = 16.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(spacing.sectionGap),
    ) {
        // Unified Top Header: Product Wordmark + Calibrated Thermal Chip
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
                icon = CellSenseIcons.Outlined.DeviceThermostat,
                onClick = onTemperatureClick,
                accessibilityLabel = stringResource(UiR.string.cd_open_temperature),
                statusDotColor = thermalStatusColor,
            )
        }

        if (state.showBatteryOptimizationAlert) {
            BatteryOptimizationAlertCard(
                onConfigureClick = onConfigureBatteryOptimizationClick,
                onDismissClick = onDismissBatteryOptimizationAlert,
            )
        }

        // Signature Moment: Status Header Row + Hero % + 20-Segment Gauge with Scale Ticks
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(heroAccent),
                    )
                    Text(
                        text = buildHeroStatusText(state),
                        style = CellSenseTheme.typography.bodyStrong,
                        color = heroAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (!state.isLoading) {
                    Text(
                        text = stringResource(UiR.string.home_live_interval, 1),
                        style = CellSenseTheme.typography.label,
                        color = colors.onSurfaceMuted,
                        maxLines = 1,
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = state.levelPercent.toString(),
                    style = CellSenseTheme.typography.heroNumeral,
                    color = colors.onSurface,
                )
                Text(
                    text = "%",
                    style = CellSenseTheme.typography.metricNumeral,
                    color = colors.onSurfaceMuted,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
            }

            SegmentedBatteryGauge(
                levelPercent = state.levelPercent.toFloat(),
                fillColor = heroGaugeFill,
                accessibilityLabel = "${state.levelPercent}%",
                isCharging = state.isCharging && !state.isFull,
                animate = isVisible,
                trackColor = colors.surfaceRaised,
                showScaleLabels = true,
            )
        }

        // Electrical Telemetry Section: Integrated 3-Column Strip + Rate + Session & Health Pair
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
                    text = stringResource(UiR.string.home_live_sensor_badge),
                    style = CellSenseTheme.typography.label,
                    color = colors.onSurfaceMuted,
                )
            }

            // Unified 3-column Hairline Instrument Strip (Voltage · Current · Power)
            LabStatSummaryCard(
                columns = listOf(
                    LabStatColumn(
                        label = stringResource(UiR.string.metric_voltage),
                        value = TelemetryFormatters.formatVoltageVWithUnit(state.voltageMv),
                        subtitle = "${stringResource(UiR.string.metric_cell_voltage)} ›",
                        onClick = onVoltageClick,
                    ),
                    LabStatColumn(
                        label = stringResource(UiR.string.metric_current),
                        value = TelemetryFormatters.formatCurrentMa(state.currentMa, signed = true, includeUnit = true),
                        valueColor = activeAccent,
                        subtitle = "${stringResource(if (state.isCharging) UiR.string.metric_input_current else UiR.string.metric_output_current)} ›",
                        onClick = onCurrentClick,
                    ),
                    LabStatColumn(
                        label = stringResource(UiR.string.metric_power),
                        value = TelemetryFormatters.formatPowerWatts(state.powerWatts, includeUnit = true),
                        subtitle = "${stringResource(if (state.isCharging) UiR.string.metric_live_power else UiR.string.metric_live_draw)} ›",
                        onClick = onWattageClick,
                    ),
                ),
            )

            // Rate Card (quiet chrome, single active accent for speed tier & readout)
            LabSurfaceCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = 16.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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

                Spacer(modifier = Modifier.height(12.dp))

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
            }

            // 2-Column Overview Cards: Discharge Session & Battery Health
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
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(UiR.string.home_discharge_session),
                                    style = CellSenseTheme.typography.label,
                                    color = colors.onSurfaceMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = CellSenseIcons.Outlined.NorthEast,
                                    contentDescription = null,
                                    tint = colors.onSurfaceMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }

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
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Column {
                            Spacer(modifier = Modifier.height(12.dp))
                            LabOutlineDivider()
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(UiR.string.home_session_details),
                                style = CellSenseTheme.typography.labelStrong,
                                color = colors.onSurfaceMuted,
                                maxLines = 1,
                            )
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
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(UiR.string.home_battery_health),
                                    style = CellSenseTheme.typography.label,
                                    color = colors.onSurfaceMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = CellSenseIcons.Outlined.NorthEast,
                                    contentDescription = null,
                                    tint = colors.onSurfaceMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }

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

                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = state.healthPercent?.let { "$it%" } ?: "--%",
                                    style = CellSenseTheme.typography.metricNumeral,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                )
                                Text(
                                    text = healthLabel,
                                    style = CellSenseTheme.typography.labelStrong,
                                    color = healthColor,
                                    modifier = Modifier.padding(bottom = 3.dp),
                                    maxLines = 1,
                                )
                            }

                            val healthSubtext = if (state.needsDesignCapacitySetup) {
                                stringResource(UiR.string.home_health_set_design_cap)
                            } else {
                                stringResource(
                                    UiR.string.home_capacity_pair,
                                    state.estimatedCapMah?.let {
                                        TelemetryFormatters.formatCapacityMah(it, includeUnit = false)
                                    } ?: "--",
                                    state.designCapMah?.let {
                                        TelemetryFormatters.formatCapacityMah(it, includeUnit = true)
                                    } ?: "-- mAh",
                                )
                            }
                            Text(
                                text = healthSubtext,
                                style = CellSenseTheme.typography.label,
                                color = colors.onSurfaceMuted,
                                maxLines = if (state.needsDesignCapacitySetup) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Column {
                            Spacer(modifier = Modifier.height(12.dp))
                            val fraction = state.healthPercent?.let { (it / 100f).coerceIn(0.05f, 1f) } ?: 0f
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CellSenseTheme.shapes.pill)
                                    .background(colors.outline),
                            ) {
                                if (fraction > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(fraction)
                                            .fillMaxHeight()
                                            .clip(CellSenseTheme.shapes.pill)
                                            .background(colors.positive),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Chart 1: Charging / Discharge Power by Level (interactive scrubbable)
        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = 16.dp,
        ) {
            val activeScrubLevel = scrubLevelIndex?.takeIf { it in state.powerByLevelPoints.indices }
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
                    modifier = Modifier.weight(1f),
                )
                if (activeScrubLevel != null) {
                    val pt = state.powerByLevelPoints[activeScrubLevel]
                    val levelPct = if (state.isCharging) {
                        (pt.xFraction * 100f).roundToInt()
                    } else {
                        ((1f - pt.xFraction) * 100f).roundToInt()
                    }
                    HomeLiveResetPill(
                        label = "$levelPct% · ${TelemetryFormatters.formatPowerWatts(pt.yValue)}",
                        onClick = { scrubLevelIndex = null },
                        accentColor = activeAccent,
                    )
                } else {
                    Text(
                        text = if (state.isCharging) "0–100%" else "100–0%",
                        style = CellSenseTheme.typography.label,
                        color = colors.onSurfaceMuted,
                    )
                }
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
                dashedGrid = true,
                showVerticalGrid = false,
                showEndpointDot = true,
                markerPointLabel = "${state.levelPercent}%",
                chartHeight = 148.dp,
                selectedIndex = activeScrubLevel,
                onPointScrubbed = { scrubLevelIndex = it },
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

        // Chart 2: Charging / Discharge Profile (Dual Axis, interactive scrubbable)
        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = 16.dp,
        ) {
            val activeScrubProfile = scrubProfileIndex?.takeIf { it in state.profilePowerPoints.indices }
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
                    if (activeScrubProfile != null) {
                        val wattsPt = state.profilePowerPoints[activeScrubProfile]
                        val tempPt = state.profileTempPoints.getOrNull(activeScrubProfile)
                        val readout = if (tempPt != null) {
                            "${TelemetryFormatters.formatPowerWatts(wattsPt.yValue)} · ${TelemetryFormatters.formatTemperature(tempPt.yValue, state.temperatureUnit)}"
                        } else {
                            TelemetryFormatters.formatPowerWatts(wattsPt.yValue)
                        }
                        HomeLiveResetPill(
                            label = readout,
                            onClick = { scrubProfileIndex = null },
                            accentColor = activeAccent,
                        )
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = stringResource(
                                    if (state.isCharging) UiR.string.home_legend_charging_speed else UiR.string.home_legend_drain_rate,
                                ),
                                style = CellSenseTheme.typography.labelStrong,
                                color = activeAccent,
                            )
                            Text(
                                text = stringResource(UiR.string.home_legend_temperature),
                                style = CellSenseTheme.typography.label,
                                color = colors.onSurfaceMuted,
                            )
                        }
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
                selectedIndex = activeScrubProfile,
                onPointScrubbed = { scrubProfileIndex = it },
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
private fun BatteryOptimizationAlertCard(
    onConfigureClick: () -> Unit,
    onDismissClick: () -> Unit,
) {
    val colors = CellSenseTheme.colors
    val spacing = CellSenseTheme.spacing
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CellSenseTheme.shapes.panel,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.discharge.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = CellSenseIcons.Outlined.WarningAmber,
                    contentDescription = null,
                    tint = colors.discharge,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(UiR.string.home_battery_opt_alert_title),
                    style = CellSenseTheme.typography.sectionTitle,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = stringResource(UiR.string.home_battery_opt_alert_body),
                style = CellSenseTheme.typography.body,
                color = colors.onSurfaceMuted,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onConfigureClick,
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchTarget),
                    shape = CellSenseTheme.shapes.control,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.discharge,
                        contentColor = colors.onDischarge,
                    ),
                ) {
                    Text(
                        text = stringResource(UiR.string.home_battery_opt_alert_action),
                        style = CellSenseTheme.typography.unitStrong,
                    )
                }
                TextButton(
                    onClick = onDismissClick,
                    modifier = Modifier.defaultMinSize(minHeight = spacing.touchTarget),
                ) {
                    Text(
                        text = stringResource(UiR.string.home_battery_opt_alert_dismiss),
                        style = CellSenseTheme.typography.bodyStrong,
                        color = colors.onSurfaceMuted,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeLiveResetPill(
    label: String,
    accentColor: Color,
    onClick: () -> Unit,
) {
    val colors = CellSenseTheme.colors
    Row(
        modifier = Modifier
            .clip(CellSenseTheme.shapes.control)
            .background(colors.surfaceRaised)
            .border(1.dp, colors.outline, CellSenseTheme.shapes.control)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = CellSenseTheme.typography.labelStrong,
            color = accentColor,
            maxLines = 1,
        )
        Text(
            text = "×",
            style = CellSenseTheme.typography.labelStrong,
            color = colors.onSurfaceMuted,
        )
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

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14)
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
