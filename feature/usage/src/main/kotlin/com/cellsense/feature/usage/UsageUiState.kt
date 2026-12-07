package com.cellsense.feature.usage

import androidx.compose.runtime.Immutable
import com.cellsense.core.designsystem.components.DailyBarEntry
import com.cellsense.core.model.UsageBucketKind
import com.cellsense.core.model.UsageSortMode
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

enum class UsagePeriodScope {
    SELECTED_DAY,
    SEVEN_DAYS,
}

@Immutable
data class UsageAppRowUi(
    val packageName: String,
    val appLabel: String,
    val foregroundMs: Long,
    val measuredMah: Int,
    val progressFraction: Float,
    val isSystemOrBackground: Boolean,
    val screenSharePercent: Int = 0,
    val estimatedMah: Int = measuredMah,
    val isEstimated: Boolean = false,
    val isOutlier: Boolean = false,
    val bucketKind: UsageBucketKind = if (isSystemOrBackground) {
        UsageBucketKind.LEGACY_SYSTEM_BACKGROUND
    } else {
        UsageBucketKind.USER_APP
    },
)

@Immutable
data class UsageUiState(
    val dailyAvgScreenOnMs: Long = 0L,
    val sevenDayTotalScreenOnMs: Long = 0L,
    val selectedScreenOnMs: Long = 0L,
    val selectedDrainMah: Int = 0,
    val activeAppsCount: Int = 0,
    val dailyBars: ImmutableList<DailyBarEntry> = persistentListOf(),
    val barYAxisLabels: ImmutableList<String> = persistentListOf(),
    val selectedDayIndex: Int = 6,
    val selectedEpochDay: Long? = null,
    val periodScope: UsagePeriodScope = UsagePeriodScope.SELECTED_DAY,
    val selectedDayLabel: String = "",
    val sortMode: UsageSortMode = UsageSortMode.BY_BATTERY,
    val apps: ImmutableList<UsageAppRowUi> = persistentListOf(),
    val totalAppsCount: Int = 0,
    val hasUsagePermission: Boolean = false,
    val showAllApps: Boolean = false,
    val dataCoveragePercent: Int? = null,
)
