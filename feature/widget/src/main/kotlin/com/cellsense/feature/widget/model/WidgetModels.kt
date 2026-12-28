package com.cellsense.feature.widget.model

import com.cellsense.core.model.AppLanguage
import com.cellsense.core.model.BatteryHealthTier
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.ChargingSession
import com.cellsense.core.model.DischargeSession
import com.cellsense.core.model.DrainTier
import com.cellsense.core.model.SpeedTier
import com.cellsense.core.model.TemperatureUnit

enum class WidgetThemeMode {
    FOLLOW_APP,
    SYSTEM,
    DARK,
    LIGHT,
}

enum class WidgetBackgroundStyle(val alpha: Float) {
    SOLID(1.0f),
    TRANSLUCENT(0.86f),
    GLASS(0.70f),
}

enum class WidgetDashboardFooterMode {
    SESSIONS_AND_HEALTH,
    APP_DRAIN,
}

data class WidgetInstanceConfig(
    val themeMode: WidgetThemeMode = WidgetThemeMode.FOLLOW_APP,
    val backgroundStyle: WidgetBackgroundStyle = WidgetBackgroundStyle.SOLID,
    val footerMode: WidgetDashboardFooterMode? = null,
)

enum class WidgetSizeVariant(
    val defaultFooterMode: WidgetDashboardFooterMode,
    val isDashboard: Boolean = false,
) {
    STRIP_4X1(WidgetDashboardFooterMode.SESSIONS_AND_HEALTH),
    COMPACT_2X2(WidgetDashboardFooterMode.SESSIONS_AND_HEALTH),
    WIDE_4X2(WidgetDashboardFooterMode.SESSIONS_AND_HEALTH),
    TALL_2X3(WidgetDashboardFooterMode.SESSIONS_AND_HEALTH),
    DASHBOARD_4X4_HEALTH(WidgetDashboardFooterMode.SESSIONS_AND_HEALTH, isDashboard = true),
    DASHBOARD_4X4_USAGE(WidgetDashboardFooterMode.APP_DRAIN, isDashboard = true),
}

data class WidgetSparkPoint(
    val timestampMs: Long,
    val powerWatts: Float,
    val levelPercent: Int,
    val tempCelsius: Float,
    val isCharging: Boolean,
)

data class WidgetTopAppItem(
    val packageName: String,
    val appLabel: String,
    val drainMah: Double,
    val foregroundMs: Long,
    val shareFraction: Float,
    val isOutlier: Boolean = false,
)

data class WidgetUiState(
    val levelPercent: Int = 0,
    val status: ChargeStatus = ChargeStatus.UNKNOWN,
    val isCharging: Boolean = false,
    val isFull: Boolean = false,
    val voltageMv: Int = 0,
    val currentMa: Int = 0,
    val powerWatts: Float = 0f,
    val temperatureCelsius: Float = 25f,
    val temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val themeMode: WidgetThemeMode = WidgetThemeMode.FOLLOW_APP,
    val backgroundStyle: WidgetBackgroundStyle = WidgetBackgroundStyle.SOLID,
    val footerMode: WidgetDashboardFooterMode = WidgetDashboardFooterMode.SESSIONS_AND_HEALTH,
    val isDarkTheme: Boolean = true,
    val isMonitorEnabled: Boolean = true,
    val isStale: Boolean = false,
    val ageMinutes: Long = 0L,
    val lastUpdatedMs: Long = 0L,
    val chargeRatePctPerMin: Float = 0f,
    val drainRatePctPerHour: Float = 0f,
    val speedTier: SpeedTier = SpeedTier.NORMAL,
    val drainTier: DrainTier = DrainTier.STEADY,
    val timeToFullMs: Long? = null,
    val estimatedTotalLifeMs: Long? = null,
    val estimatedScreenOnLeftMs: Long? = null,
    val healthPercent: Int? = null,
    val healthTier: BatteryHealthTier = BatteryHealthTier.CALIBRATING,
    val estimatedCapMah: Int? = null,
    val designCapMah: Int? = null,
    val chargeCycles: Int = 0,
    val validSessionCount: Int = 0,
    val latestChargingSession: ChargingSession? = null,
    val latestDischargeSession: DischargeSession? = null,
    val trendPoints: List<WidgetSparkPoint> = emptyList(),
    val trendAvgWatts: Float = 0f,
    val trendPeakTempC: Float = 25f,
    val hasUsagePermission: Boolean = false,
    val topDrainApps: List<WidgetTopAppItem> = emptyList(),
)
