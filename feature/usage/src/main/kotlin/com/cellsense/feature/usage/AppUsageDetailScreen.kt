package com.cellsense.feature.usage

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.cellsense.core.designsystem.icons.CellSenseIcons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cellsense.core.designsystem.components.DailyBarChart
import com.cellsense.core.designsystem.components.DailyBarEntry
import com.cellsense.core.designsystem.components.LabBannerCard
import com.cellsense.core.designsystem.components.LabDetailTopBar
import com.cellsense.core.designsystem.components.LabExpandableNoteCard
import com.cellsense.core.designsystem.components.LabKeyValueRow
import com.cellsense.core.designsystem.components.LabOutlineDivider
import com.cellsense.core.designsystem.components.LabStatColumn
import com.cellsense.core.designsystem.components.LabStatSummaryCard
import com.cellsense.core.designsystem.components.LabStatusChip
import com.cellsense.core.designsystem.components.LabSurfaceCard
import com.cellsense.core.designsystem.components.SegmentedPillBar
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import com.cellsense.core.model.UsageAttributionLimits
import com.cellsense.core.model.UsageBucketKind
import com.cellsense.core.ui.accessibility.sectionHeading
import com.cellsense.core.ui.format.TelemetryFormatters
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlin.math.abs
import com.cellsense.core.ui.R as UiR

@Composable
fun AppUsageDetailRoute(
    packageName: String,
    initialEpochDay: Long?,
    appLabelHint: String,
    bucketKindName: String,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    isVisible: Boolean = true,
    viewModel: AppUsageDetailViewModel = hiltViewModel<AppUsageDetailViewModel, AppUsageDetailViewModel.Factory> { factory ->
        factory.create(
            packageName = packageName,
            initialEpochDay = initialEpochDay,
            appLabelHint = appLabelHint,
            bucketKindName = bucketKindName,
        )
    },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var skipInitialResume by remember { mutableStateOf(true) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (skipInitialResume) {
            skipInitialResume = false
        } else {
            viewModel.syncClockAndRefresh()
        }
    }

    LaunchedEffect(isVisible) {
        if (!isVisible) return@LaunchedEffect
        while (true) {
            viewModel.syncClockAndRefresh()
            delay(30_000L)
        }
    }

    AppUsageDetailScreen(
        state = state,
        onBackClick = onBackClick,
        onSelectDay = viewModel::selectDay,
        onSelectPeriodScope = viewModel::selectPeriodScope,
        onSelectChartMetric = viewModel::selectChartMetric,
        ioDispatcher = viewModel.ioDispatcher,
        modifier = modifier,
    )
}

@Composable
fun AppUsageDetailScreen(
    state: AppUsageDetailUiState,
    onBackClick: () -> Unit,
    onSelectDay: (Int) -> Unit,
    onSelectPeriodScope: (UsagePeriodScope) -> Unit,
    onSelectChartMetric: (AppDetailChartMetric) -> Unit,
    modifier: Modifier = Modifier,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    val colors = CellSenseTheme.colors
    val spacing = CellSenseTheme.spacing
    val isStandbyBucket = state.bucketKind == UsageBucketKind.SCREEN_OFF_STANDBY

    val scopeLabels = mapOf(
        UsagePeriodScope.SELECTED_DAY to stringResource(UiR.string.usage_scope_daily),
        UsagePeriodScope.SEVEN_DAYS to stringResource(UiR.string.usage_scope_all),
    )
    val chartMetricLabels = mapOf(
        AppDetailChartMetric.SCREEN_TIME to stringResource(UiR.string.app_detail_chart_time),
        AppDetailChartMetric.BATTERY_DRAIN to stringResource(UiR.string.app_detail_chart_battery),
    )

    val displayTitle = when (state.bucketKind) {
        UsageBucketKind.SCREEN_OFF_STANDBY -> stringResource(UiR.string.usage_screen_off_standby)
        UsageBucketKind.SYSTEM_LAUNCHER -> stringResource(UiR.string.usage_system_launcher)
        UsageBucketKind.LEGACY_SYSTEM_BACKGROUND -> stringResource(UiR.string.usage_system_background)
        UsageBucketKind.USER_APP -> state.appLabel.ifBlank { state.packageName }
    }
    val displaySubtitle = when (state.bucketKind) {
        UsageBucketKind.SCREEN_OFF_STANDBY -> stringResource(UiR.string.app_detail_screen_off_sub)
        UsageBucketKind.SYSTEM_LAUNCHER -> stringResource(UiR.string.app_detail_system_launcher_sub)
        UsageBucketKind.LEGACY_SYSTEM_BACKGROUND -> stringResource(UiR.string.app_detail_system_legacy_sub)
        UsageBucketKind.USER_APP -> state.packageName
    }

    val activeScopeCaption = if (state.periodScope == UsagePeriodScope.SEVEN_DAYS) {
        stringResource(UiR.string.usage_scope_7_days)
    } else {
        state.activeScopeCaption.ifBlank { stringResource(UiR.string.usage_today) }
    }

    val effectiveMah = when {
        state.isOutlier -> state.measuredMah
        state.isEstimated -> state.estimatedMah
        else -> state.measuredMah
    }
    val hasDisplayMah = effectiveMah > 0
    val outlierLimitLabel = TelemetryFormatters.formatCurrentMa(
        UsageAttributionLimits.OUTLIER_MAX_SCREEN_ON_MA.toInt(),
        signed = false,
    )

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
            title = stringResource(UiR.string.app_detail_title),
            onBackClick = onBackClick,
            backContentDescription = stringResource(UiR.string.cd_back_usage),
        )

        // App Identity Header + Period Scope Control
        AppDetailIdentityHeader(
            packageName = state.packageName,
            title = displayTitle,
            subtitle = displaySubtitle,
            bucketKind = state.bucketKind,
            isSystemBucket = state.isSystemBucket,
            periodScope = state.periodScope,
            scopeLabels = scopeLabels,
            onSelectPeriodScope = onSelectPeriodScope,
            ioDispatcher = ioDispatcher,
        )

        // Hero 3-Column Metrics: Screen time · Share of screen · Est. battery
        val screenTimeText = TelemetryFormatters.formatUsageDurationMillis(state.foregroundMs)
        val shareText = when {
            isStandbyBucket -> stringResource(UiR.string.not_available)
            state.isSubOnePercentShare -> stringResource(UiR.string.app_detail_share_sub_one)
            state.denominatorScreenOnMs > 0L -> "${state.screenSharePercent}%"
            else -> stringResource(UiR.string.not_available)
        }
        val shareSubtitle = if (!isStandbyBucket && state.denominatorScreenOnMs > 0L) {
            stringResource(
                UiR.string.app_detail_share_of_total,
                TelemetryFormatters.formatUsageDurationMillis(state.denominatorScreenOnMs),
            )
        } else {
            null
        }
        val formattedMah = if (hasDisplayMah) {
            TelemetryFormatters.formatCapacityMah(effectiveMah)
        } else {
            stringResource(UiR.string.not_available)
        }
        val batteryText = when {
            state.isOutlier && !hasDisplayMah -> stringResource(UiR.string.usage_outlier_badge)
            hasDisplayMah && state.isEstimated -> stringResource(UiR.string.usage_est_prefix, formattedMah)
            else -> formattedMah
        }
        val batterySubtitle = when {
            state.isOutlier -> "${stringResource(UiR.string.usage_outlier_badge)} · > $outlierLimitLabel"
            state.isEstimated && state.measuredMah > 0 -> stringResource(
                UiR.string.app_detail_measured_only,
                TelemetryFormatters.formatCapacityMah(state.measuredMah, includeUnit = false),
            )
            state.isEstimated && hasDisplayMah -> stringResource(UiR.string.app_detail_estimated_short)
            hasDisplayMah -> stringResource(UiR.string.app_detail_measured_short)
            else -> null
        }

        LabStatSummaryCard(
            columns = listOf(
                LabStatColumn(
                    label = stringResource(UiR.string.app_detail_screen_time),
                    value = screenTimeText,
                    valueColor = if (state.foregroundMs > 0L) colors.discharge else colors.onSurfaceMuted,
                    subtitle = activeScopeCaption,
                ),
                LabStatColumn(
                    label = stringResource(UiR.string.app_detail_share_of_screen),
                    value = shareText,
                    subtitle = shareSubtitle,
                ),
                LabStatColumn(
                    label = stringResource(UiR.string.app_detail_est_battery),
                    value = batteryText,
                    valueColor = when {
                        state.isOutlier -> colors.negative
                        hasDisplayMah && !isStandbyBucket -> colors.discharge
                        hasDisplayMah -> colors.onSurface
                        else -> colors.onSurfaceMuted
                    },
                    subtitle = batterySubtitle,
                ),
            ),
        )

        if (state.isOutlier) {
            LabBannerCard(
                text = stringResource(UiR.string.app_detail_outlier_notice, outlierLimitLabel),
                icon = CellSenseIcons.Outlined.WarningAmber,
                accentColor = colors.negative,
                isMultiline = true,
            )
        }

        // 7-Day Interactive Trend Graph (Time vs Battery)
        AppDetailTrendChartCard(
            state = state,
            isStandbyBucket = isStandbyBucket,
            chartMetricLabels = chartMetricLabels,
            onSelectDay = onSelectDay,
            onSelectChartMetric = onSelectChartMetric,
        )

        // Session Metrics Pair: Opened · Last used
        val openedValue = if (state.isSystemBucket) {
            stringResource(UiR.string.not_available)
        } else {
            stringResource(UiR.string.app_detail_opened_count, state.openedCount)
        }
        val openedSubtitle = when {
            state.isSystemBucket -> null
            state.openedDailyAvgFormatted != null -> stringResource(
                UiR.string.app_detail_opened_daily_avg,
                state.openedDailyAvgFormatted,
            )
            state.openedFromMidnightCarryover -> stringResource(UiR.string.app_detail_opened_midnight)
            state.openedCount == 1 -> stringResource(UiR.string.app_detail_opened_sub_single)
            else -> stringResource(UiR.string.app_detail_opened_sub_plural)
        }
        val (lastUsedValue, lastUsedSubtitle) = resolveLastUsedText(state.lastUsed)

        LabStatSummaryCard(
            columns = listOf(
                LabStatColumn(
                    label = stringResource(UiR.string.app_detail_opened),
                    value = openedValue,
                    subtitle = openedSubtitle,
                ),
                LabStatColumn(
                    label = stringResource(UiR.string.app_detail_last_used),
                    value = lastUsedValue,
                    subtitle = lastUsedSubtitle,
                ),
            ),
        )

        // Drain in Use + Device Benchmark Comparison Card
        AppDetailDrainRateCard(
            state = state,
            isStandbyBucket = isStandbyBucket,
        )

        // Foreground & Attribution Breakdown Card
        LabSurfaceCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = 0.dp,
        ) {
            LabKeyValueRow(
                label = stringResource(UiR.string.app_detail_attribution_title),
                value = activeScopeCaption,
                isTitleRow = true,
            )
            if (isStandbyBucket) {
                LabOutlineDivider()
                LabKeyValueRow(
                    label = stringResource(UiR.string.app_detail_screen_off_duration),
                    value = TelemetryFormatters.formatUsageDurationMillis(state.screenOffDurationMs),
                )
            } else {
                LabOutlineDivider()
                LabKeyValueRow(
                    label = stringResource(UiR.string.app_detail_on_battery_fg),
                    value = TelemetryFormatters.formatUsageDurationMillis(state.measuredForegroundMs),
                )
                LabOutlineDivider()
                LabKeyValueRow(
                    label = stringResource(UiR.string.app_detail_on_charger_fg),
                    value = TelemetryFormatters.formatUsageDurationMillis(state.chargingForegroundMs),
                )
            }
            if (!state.isOutlier && hasDisplayMah && state.dayTotalDrainMah > 0) {
                LabOutlineDivider()
                LabKeyValueRow(
                    label = stringResource(UiR.string.app_detail_day_drain_share),
                    value = "${state.dayDrainSharePercent}%",
                    caption = "${TelemetryFormatters.formatCapacityMah(effectiveMah)} ${stringResource(UiR.string.app_detail_share_of_total, TelemetryFormatters.formatCapacityMah(state.dayTotalDrainMah))}",
                )
            }
        }

        LabExpandableNoteCard(
            title = stringResource(UiR.string.app_detail_edu_title),
            body = stringResource(UiR.string.app_detail_edu_body),
        )
    }
}

@Composable
private fun AppDetailIdentityHeader(
    packageName: String,
    title: String,
    subtitle: String,
    bucketKind: UsageBucketKind,
    isSystemBucket: Boolean,
    periodScope: UsagePeriodScope,
    scopeLabels: Map<UsagePeriodScope, String>,
    onSelectPeriodScope: (UsagePeriodScope) -> Unit,
    ioDispatcher: CoroutineDispatcher,
) {
    val colors = CellSenseTheme.colors
    val iconBitmap = rememberAppIconBitmap(
        packageName = packageName,
        isSystemOrBackground = isSystemBucket,
        ioDispatcher = ioDispatcher,
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CellSenseTheme.shapes.control)
                .background(colors.surface)
                .border(1.dp, colors.outline, CellSenseTheme.shapes.control),
            contentAlignment = Alignment.Center,
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                )
            } else {
                Icon(
                    imageVector = when (bucketKind) {
                        UsageBucketKind.SCREEN_OFF_STANDBY -> CellSenseIcons.Outlined.DarkMode
                        UsageBucketKind.SYSTEM_LAUNCHER,
                        UsageBucketKind.LEGACY_SYSTEM_BACKGROUND -> CellSenseIcons.Outlined.Memory
                        UsageBucketKind.USER_APP -> CellSenseIcons.Outlined.Apps
                    },
                    contentDescription = null,
                    tint = when (bucketKind) {
                        UsageBucketKind.SCREEN_OFF_STANDBY -> colors.onSurfaceMuted
                        UsageBucketKind.SYSTEM_LAUNCHER,
                        UsageBucketKind.LEGACY_SYSTEM_BACKGROUND -> colors.charge
                        UsageBucketKind.USER_APP -> colors.discharge
                    },
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = CellSenseTheme.typography.sectionTitle,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.sectionHeading(),
            )
            Text(
                text = subtitle,
                style = CellSenseTheme.typography.label,
                color = colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        SegmentedPillBar(
            options = UsagePeriodScope.entries,
            selectedOption = periodScope,
            onOptionSelected = onSelectPeriodScope,
            labelProvider = { scopeLabels[it] ?: it.name },
            horizontalPadding = 10.dp,
            compactText = true,
        )
    }
}

@Composable
private fun AppDetailTrendChartCard(
    state: AppUsageDetailUiState,
    isStandbyBucket: Boolean,
    chartMetricLabels: Map<AppDetailChartMetric, String>,
    onSelectDay: (Int) -> Unit,
    onSelectChartMetric: (AppDetailChartMetric) -> Unit,
) {
    val colors = CellSenseTheme.colors
    val barColor = if (isStandbyBucket) colors.onSurfaceMuted else colors.discharge
    val subtitleText = if (state.chartSubtitleKind == AppDetailChartMetric.BATTERY_DRAIN) {
        stringResource(UiR.string.app_detail_chart_total_mah_sub, state.chartSubtitleValue)
    } else {
        stringResource(UiR.string.app_detail_chart_avg_sub, state.chartSubtitleValue)
    }
    val pillCaption = if (state.periodScope == UsagePeriodScope.SEVEN_DAYS) {
        stringResource(UiR.string.usage_scope_7_days)
    } else {
        state.chartActiveDayLabel.ifBlank { stringResource(UiR.string.usage_today) }
    }

    LabSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = 16.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(UiR.string.app_detail_chart_title),
                    style = CellSenseTheme.typography.sectionTitle,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.sectionHeading(),
                )
                Text(
                    text = subtitleText,
                    style = CellSenseTheme.typography.label,
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            SegmentedPillBar(
                options = AppDetailChartMetric.entries,
                selectedOption = state.chartMetric,
                onOptionSelected = onSelectChartMetric,
                labelProvider = { chartMetricLabels[it] ?: it.name },
                horizontalPadding = 10.dp,
                compactText = true,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = state.chartHeroValue.ifBlank { stringResource(UiR.string.not_available) },
                style = CellSenseTheme.typography.readoutNumeral,
                color = barColor,
                maxLines = 1,
            )

            Row(
                modifier = Modifier
                    .clip(CellSenseTheme.shapes.chip)
                    .background(colors.surfaceRaised)
                    .border(1.dp, colors.outline, CellSenseTheme.shapes.chip)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = CellSenseIcons.Outlined.CalendarToday,
                    contentDescription = null,
                    tint = colors.onSurfaceMuted,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = pillCaption,
                    style = CellSenseTheme.typography.labelStrong,
                    color = colors.onSurface,
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (state.dailyBars.isNotEmpty()) {
            DailyBarChart(
                entries = state.dailyBars,
                selectedIndex = state.selectedDayIndex,
                onBarSelected = onSelectDay,
                barColor = barColor,
                yAxisLabels = state.barYAxisLabels,
                minBarFraction = 0.02f,
            )
        }
    }
}

@Composable
private fun AppDetailDrainRateCard(
    state: AppUsageDetailUiState,
    isStandbyBucket: Boolean,
) {
    val colors = CellSenseTheme.colors
    val tierColor = when (state.drainTier) {
        AppDrainTier.LIGHT -> colors.positive
        AppDrainTier.TYPICAL -> colors.discharge
        AppDrainTier.HEAVY -> colors.charge
        AppDrainTier.UNAVAILABLE -> if (state.drainRateStatus == AppDrainRateStatus.OUTLIER) {
            colors.negative
        } else {
            colors.onSurfaceMuted
        }
    }
    val tierLabel = when {
        state.drainRateStatus == AppDrainRateStatus.OUTLIER -> stringResource(UiR.string.app_detail_tier_anomaly)
        state.drainTier == AppDrainTier.LIGHT -> stringResource(UiR.string.app_detail_tier_light)
        state.drainTier == AppDrainTier.TYPICAL -> stringResource(UiR.string.app_detail_tier_typical)
        state.drainTier == AppDrainTier.HEAVY -> stringResource(UiR.string.app_detail_tier_heavy)
        else -> stringResource(UiR.string.app_detail_tier_calibrating)
    }

    val pct = state.drainInUsePctPerHrFormatted.orEmpty()
    val measuredDur = TelemetryFormatters.formatUsageDurationMillis(state.drainRateMeasuredMs)
    val subtitleText = when (state.drainRateStatus) {
        AppDrainRateStatus.MEASURED -> if (pct.isNotBlank()) {
            stringResource(UiR.string.app_detail_drain_rate_sub, pct, measuredDur)
        } else {
            stringResource(UiR.string.app_detail_drain_rate_sub_no_pct, measuredDur)
        }
        AppDrainRateStatus.SEVEN_DAY_FALLBACK -> if (pct.isNotBlank()) {
            stringResource(UiR.string.app_detail_drain_rate_7d_fallback, pct)
        } else {
            stringResource(UiR.string.app_detail_drain_rate_7d_fallback_no_pct)
        }
        AppDrainRateStatus.STANDBY_MEASURED -> if (pct.isNotBlank()) {
            stringResource(UiR.string.app_detail_standby_rate_sub, pct, measuredDur)
        } else {
            stringResource(UiR.string.app_detail_standby_rate_sub_no_pct, measuredDur)
        }
        AppDrainRateStatus.CALIBRATING -> stringResource(UiR.string.app_detail_drain_calibrating)
        AppDrainRateStatus.CHARGER_ONLY -> stringResource(UiR.string.app_detail_drain_no_battery)
        AppDrainRateStatus.OUTLIER -> stringResource(
            UiR.string.app_detail_outlier_notice,
            TelemetryFormatters.formatCurrentMa(
                UsageAttributionLimits.OUTLIER_MAX_SCREEN_ON_MA.toInt(),
                signed = false,
            ),
        )
    }

    LabSurfaceCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = 16.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(
                        if (isStandbyBucket) UiR.string.app_detail_standby_drain else UiR.string.app_detail_drain_in_use,
                    ),
                    style = CellSenseTheme.typography.sectionTitle,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.sectionHeading(),
                )
                Text(
                    text = subtitleText,
                    style = CellSenseTheme.typography.label,
                    color = colors.onSurfaceMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            LabStatusChip(
                text = tierLabel,
                accentColor = tierColor,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val rateValueText = state.drainInUseMa?.let {
                TelemetryFormatters.formatCurrentMa(it, signed = false, includeUnit = true)
            } ?: stringResource(UiR.string.not_available)

            Text(
                text = rateValueText,
                style = CellSenseTheme.typography.readoutNumeral,
                color = if (state.drainInUseMa != null) tierColor else colors.onSurfaceMuted,
                maxLines = 1,
            )
            if (state.drainInUseMa != null && pct.isNotBlank()) {
                Text(
                    text = stringResource(UiR.string.app_detail_drain_per_hr, pct),
                    style = CellSenseTheme.typography.unitStrong,
                    color = colors.onSurfaceMuted,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }

        val appMa = state.drainInUseMa
        val deviceAvgMa = state.deviceComparisonAvgMa
        if (appMa != null && appMa > 0 && deviceAvgMa != null && deviceAvgMa > 0) {
            Spacer(modifier = Modifier.height(14.dp))
            LabOutlineDivider()
            Spacer(modifier = Modifier.height(12.dp))

            val maxScale = maxOf(appMa, deviceAvgMa).toFloat().coerceAtLeast(1f)
            val appFraction = (appMa.toFloat() / maxScale).coerceIn(0.05f, 1f)
            val deviceFraction = (deviceAvgMa.toFloat() / maxScale).coerceIn(0.05f, 1f)
            val delta = state.deltaVsDevicePct ?: 0
            val deltaText = when {
                delta >= 5 -> stringResource(UiR.string.app_detail_delta_above, delta)
                delta <= -5 -> stringResource(UiR.string.app_detail_delta_below, abs(delta))
                else -> stringResource(UiR.string.app_detail_delta_same)
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BenchmarkTrackRow(
                    leftLabel = stringResource(
                        if (isStandbyBucket) UiR.string.app_detail_benchmark_screen_off else UiR.string.app_detail_benchmark_this_app,
                        TelemetryFormatters.formatCurrentMa(appMa, signed = false),
                    ),
                    rightLabel = deltaText,
                    rightColor = tierColor,
                    fraction = appFraction,
                    barColor = tierColor,
                )
                BenchmarkTrackRow(
                    leftLabel = stringResource(
                        if (isStandbyBucket) UiR.string.app_detail_benchmark_off_avg else UiR.string.app_detail_benchmark_device_avg,
                        TelemetryFormatters.formatCurrentMa(deviceAvgMa, signed = false),
                    ),
                    rightLabel = null,
                    rightColor = colors.onSurfaceMuted,
                    fraction = deviceFraction,
                    barColor = colors.onSurfaceMuted.copy(alpha = 0.6f),
                )
            }
        }
    }
}

@Composable
private fun BenchmarkTrackRow(
    leftLabel: String,
    rightLabel: String?,
    rightColor: Color,
    fraction: Float,
    barColor: Color,
) {
    val colors = CellSenseTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = leftLabel,
                style = CellSenseTheme.typography.labelStrong,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (!rightLabel.isNullOrBlank()) {
                Text(
                    text = rightLabel,
                    style = CellSenseTheme.typography.labelStrong,
                    color = rightColor,
                    maxLines = 1,
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CellSenseTheme.shapes.pill)
                .background(colors.outline),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .fillMaxHeight()
                    .clip(CellSenseTheme.shapes.pill)
                    .background(barColor),
            )
        }
    }
}

@Composable
private fun resolveLastUsedText(lastUsed: LastUsedDisplayUi): Pair<String, String?> = when (lastUsed.kind) {
    LastUsedKind.NONE -> stringResource(UiR.string.not_available) to null
    LastUsedKind.JUST_NOW -> stringResource(UiR.string.app_detail_just_now) to lastUsed.clockText
    LastUsedKind.MINUTES_AGO -> stringResource(UiR.string.app_detail_mins_ago, lastUsed.deltaUnits) to
        stringResource(UiR.string.app_detail_today_clock, lastUsed.clockText)
    LastUsedKind.HOURS_AGO_TODAY -> lastUsed.clockText to stringResource(UiR.string.app_detail_hours_ago, lastUsed.deltaUnits)
    LastUsedKind.YESTERDAY -> lastUsed.clockText to stringResource(UiR.string.app_detail_yesterday)
    LastUsedKind.OLDER_DATE -> lastUsed.clockText to lastUsed.dateText
}

@Preview(showBackground = true, backgroundColor = 0xFF141415)
@Composable
private fun AppUsageDetailScreenPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
        AppUsageDetailScreen(
            state = sampleAppUsageDetailPreviewState(),
            onBackClick = {},
            onSelectDay = {},
            onSelectPeriodScope = {},
            onSelectChartMetric = {},
        )
    }
}

internal fun sampleAppUsageDetailPreviewState() = AppUsageDetailUiState(
    packageName = "com.google.android.youtube",
    appLabel = "YouTube",
    bucketKind = UsageBucketKind.USER_APP,
    periodScope = UsagePeriodScope.SELECTED_DAY,
    selectedDayIndex = 6,
    activeScopeCaption = "Today",
    foregroundMs = 112 * 60_000L,
    denominatorScreenOnMs = 312 * 60_000L,
    screenSharePercent = 36,
    measuredMah = 295,
    estimatedMah = 420,
    isEstimated = true,
    dayTotalDrainMah = 1_120,
    dayDrainSharePercent = 38,
    openedCount = 14,
    lastUsed = LastUsedDisplayUi(
        kind = LastUsedKind.MINUTES_AGO,
        deltaUnits = 12,
        clockText = "14:22",
    ),
    drainInUseMa = 520,
    drainInUsePctPerHrFormatted = "10.4",
    drainRateStatus = AppDrainRateStatus.MEASURED,
    drainTier = AppDrainTier.HEAVY,
    drainRateMeasuredMs = 78 * 60_000L,
    measuredForegroundMs = 78 * 60_000L,
    chargingForegroundMs = 34 * 60_000L,
    deviceComparisonAvgMa = 410,
    deltaVsDevicePct = 27,
    chartMetric = AppDetailChartMetric.SCREEN_TIME,
    dailyBars = persistentListOf(
        DailyBarEntry("M", "Mon", "48 m", 0.43f),
        DailyBarEntry("T", "Tue", "1 h 12 m", 0.64f),
        DailyBarEntry("W", "Wed", "32 m", 0.29f),
        DailyBarEntry("T", "Thu", "1 h 45 m", 0.94f),
        DailyBarEntry("F", "Fri", "54 m", 0.48f),
        DailyBarEntry("S", "Sat", "1 h 26 m", 0.77f),
        DailyBarEntry("S", "Today", "1 h 52 m", 1.0f),
    ),
    barYAxisLabels = persistentListOf("1h 52m", "56m", "0"),
    chartHeroValue = "1 h 52 m",
    chartSubtitleKind = AppDetailChartMetric.SCREEN_TIME,
    chartSubtitleValue = "1 h 10 m",
    chartActiveDayLabel = "Today",
)
