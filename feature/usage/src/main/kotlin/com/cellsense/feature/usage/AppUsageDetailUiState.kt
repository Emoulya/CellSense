package com.cellsense.feature.usage

import androidx.compose.runtime.Immutable
import com.cellsense.core.designsystem.components.DailyBarEntry
import com.cellsense.core.model.UsageBucketKind
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

enum class AppDetailChartMetric {
    SCREEN_TIME,
    BATTERY_DRAIN,
}

enum class AppDrainRateStatus {
    MEASURED,
    SEVEN_DAY_FALLBACK,
    STANDBY_MEASURED,
    CALIBRATING,
    CHARGER_ONLY,
    OUTLIER,
}

enum class AppDrainTier {
    LIGHT,
    TYPICAL,
    HEAVY,
    UNAVAILABLE,
}

enum class LastUsedKind {
    NONE,
    JUST_NOW,
    MINUTES_AGO,
    HOURS_AGO_TODAY,
    YESTERDAY,
    OLDER_DATE,
}

@Immutable
data class LastUsedDisplayUi(
    val kind: LastUsedKind = LastUsedKind.NONE,
    val lastUsedMs: Long? = null,
    val deltaUnits: Int = 0,
    val clockText: String = "",
    val dateText: String = "",
)

@Immutable
data class AppUsageDetailUiState(
    val packageName: String = "",
    val appLabel: String = "",
    val bucketKind: UsageBucketKind = UsageBucketKind.USER_APP,
    val isSystemBucket: Boolean = false,
    val periodScope: UsagePeriodScope = UsagePeriodScope.SELECTED_DAY,
    val selectedDayIndex: Int = 6,
    val selectedEpochDay: Long? = null,
    val activeScopeCaption: String = "",
    val hasUsagePermission: Boolean = true,

    // Screen time & Share of screen time
    val foregroundMs: Long = 0L,
    val denominatorScreenOnMs: Long = 0L,
    val screenSharePercent: Int = 0,
    val isSubOnePercentShare: Boolean = false,

    // Est. battery
    val measuredMah: Int = 0,
    val estimatedMah: Int = 0,
    val isEstimated: Boolean = false,
    val isOutlier: Boolean = false,
    val dayTotalDrainMah: Int = 0,
    val dayDrainSharePercent: Int = 0,

    // Opened & Last used
    val openedCount: Int = 0,
    val openedFromMidnightCarryover: Boolean = false,
    val openedDailyAvgFormatted: String? = null,
    val lastUsed: LastUsedDisplayUi = LastUsedDisplayUi(),

    // Drain in use
    val drainInUseMa: Int? = null,
    val drainInUsePctPerHrFormatted: String? = null,
    val drainRateStatus: AppDrainRateStatus = AppDrainRateStatus.CALIBRATING,
    val drainTier: AppDrainTier = AppDrainTier.UNAVAILABLE,
    val drainRateMeasuredMs: Long = 0L,
    val measuredForegroundMs: Long = 0L,
    val chargingForegroundMs: Long = 0L,
    val screenOffDurationMs: Long = 0L,
    val deviceComparisonAvgMa: Int? = null,
    val deltaVsDevicePct: Int? = null,

    // 7-day trend graph
    val chartMetric: AppDetailChartMetric = AppDetailChartMetric.SCREEN_TIME,
    val dailyBars: ImmutableList<DailyBarEntry> = persistentListOf(),
    val barYAxisLabels: ImmutableList<String> = persistentListOf(),
    val chartHeroValue: String = "",
    val chartSubtitleKind: AppDetailChartMetric = AppDetailChartMetric.SCREEN_TIME,
    val chartSubtitleValue: String = "",
    val chartActiveDayLabel: String = "",
)
