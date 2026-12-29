package com.cellsense.feature.widget.data

import com.cellsense.core.domain.repository.BatteryHardwareSource
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.domain.repository.UsageRepository
import com.cellsense.core.model.AppUsageDrain
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.PluggedType
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.ThemePreference
import com.cellsense.core.model.ThermalCondition
import com.cellsense.core.model.UsageBucketKind
import com.cellsense.core.model.UserPreferences
import com.cellsense.feature.widget.model.WidgetDashboardFooterMode
import com.cellsense.feature.widget.model.WidgetInstanceConfig
import com.cellsense.feature.widget.model.WidgetThemeMode
import com.cellsense.feature.widget.theme.WidgetThemeResolver
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetStateBuilderTest {

    @Test
    fun `theme resolver respects follow app and per-widget overrides`() {
        assertTrue(WidgetThemeResolver.resolveIsDark(WidgetThemeMode.FOLLOW_APP, ThemePreference.DARK, isSystemDark = false))
        assertFalse(WidgetThemeResolver.resolveIsDark(WidgetThemeMode.FOLLOW_APP, ThemePreference.LIGHT, isSystemDark = true))
        assertTrue(WidgetThemeResolver.resolveIsDark(WidgetThemeMode.FOLLOW_APP, ThemePreference.SYSTEM, isSystemDark = true))
        assertFalse(WidgetThemeResolver.resolveIsDark(WidgetThemeMode.LIGHT, ThemePreference.DARK, isSystemDark = true))
        assertTrue(WidgetThemeResolver.resolveIsDark(WidgetThemeMode.DARK, ThemePreference.LIGHT, isSystemDark = false))
        assertFalse(WidgetThemeResolver.resolveIsDark(WidgetThemeMode.SYSTEM, ThemePreference.DARK, isSystemDark = false))
    }

    @Test
    fun `buildState marks data stale when monitor off or snapshot older than 5 minutes`() {
        val now = 1_000_000L
        val freshSnap = sampleSnapshot(timestampMs = now - 60_000L)
        val freshState = WidgetStateBuilder.buildState(
            snapshot = freshSnap,
            prefs = UserPreferences(isBackgroundMonitorEnabled = true),
            config = WidgetInstanceConfig(),
            defaultFooterMode = WidgetDashboardFooterMode.SESSIONS_AND_HEALTH,
            isSystemDark = true,
            samples = emptyList(),
            health = null,
            latestCharging = null,
            latestDischarge = null,
            recentDischarges = emptyList(),
            hasUsagePermission = true,
            todayApps = emptyList(),
            nowMs = now,
        )
        assertFalse(freshState.isStale)

        val pausedState = WidgetStateBuilder.buildState(
            snapshot = freshSnap,
            prefs = UserPreferences(isBackgroundMonitorEnabled = false),
            config = WidgetInstanceConfig(),
            defaultFooterMode = WidgetDashboardFooterMode.SESSIONS_AND_HEALTH,
            isSystemDark = true,
            samples = emptyList(),
            health = null,
            latestCharging = null,
            latestDischarge = null,
            recentDischarges = emptyList(),
            hasUsagePermission = true,
            todayApps = emptyList(),
            nowMs = now,
        )
        assertTrue(pausedState.isStale)

        val oldState = WidgetStateBuilder.buildState(
            snapshot = sampleSnapshot(timestampMs = now - 6 * 60_000L),
            prefs = UserPreferences(isBackgroundMonitorEnabled = true),
            config = WidgetInstanceConfig(),
            defaultFooterMode = WidgetDashboardFooterMode.SESSIONS_AND_HEALTH,
            isSystemDark = true,
            samples = emptyList(),
            health = null,
            latestCharging = null,
            latestDischarge = null,
            recentDischarges = emptyList(),
            hasUsagePermission = true,
            todayApps = emptyList(),
            nowMs = now,
        )
        assertTrue(oldState.isStale)
        assertEquals(6L, oldState.ageMinutes)
    }

    @Test
    fun `buildState handles null snapshot safely and downsamples trend to max 64 points`() {
        val nullState = WidgetStateBuilder.buildState(
            snapshot = null,
            prefs = UserPreferences(),
            config = WidgetInstanceConfig(footerMode = WidgetDashboardFooterMode.APP_DRAIN),
            defaultFooterMode = WidgetDashboardFooterMode.SESSIONS_AND_HEALTH,
            isSystemDark = false,
            samples = emptyList(),
            health = null,
            latestCharging = null,
            latestDischarge = null,
            recentDischarges = emptyList(),
            hasUsagePermission = false,
            todayApps = emptyList(),
        )
        assertTrue(nullState.isStale)
        assertEquals(WidgetDashboardFooterMode.APP_DRAIN, nullState.footerMode)

        val samples = List(180) { idx ->
            TelemetrySample(
                timestampMs = idx * 10_000L,
                levelPercent = (50 + idx % 20).coerceAtMost(100),
                voltageMv = 4_000,
                currentUa = 1_500_000L,
                powerMw = 6_000 + (idx % 5) * 1_000,
                tempDeciC = 320,
                status = ChargeStatus.CHARGING,
                isScreenOn = true,
            )
        }
        val state = WidgetStateBuilder.buildState(
            snapshot = sampleSnapshot(timestampMs = 1_800_000L),
            prefs = UserPreferences(),
            config = WidgetInstanceConfig(),
            defaultFooterMode = WidgetDashboardFooterMode.SESSIONS_AND_HEALTH,
            isSystemDark = true,
            samples = samples,
            health = null,
            latestCharging = null,
            latestDischarge = null,
            recentDischarges = emptyList(),
            hasUsagePermission = true,
            todayApps = emptyList(),
            nowMs = 1_800_000L,
        )
        assertTrue(state.trendPoints.size <= 64)
        assertTrue(state.trendPoints.size > 10)
    }

    @Test
    fun `selectTopDrainApps excludes outliers and system buckets and caps at 3`() {
        val apps = listOf(
            appRow("com.a", "App A", estimatedMah = 300.0, fgMs = 1_000L),
            appRow("com.b", "App B", estimatedMah = 150.0, fgMs = 2_000L),
            appRow("com.c", "App C", estimatedMah = 100.0, fgMs = 3_000L),
            appRow("com.d", "App D", estimatedMah = 50.0, fgMs = 4_000L),
            appRow("com.outlier", "Outlier", estimatedMah = 999.0, fgMs = 1_000L, isOutlier = true),
            appRow("com.launcher", "Launcher", estimatedMah = 500.0, fgMs = 1_000L, bucket = UsageBucketKind.SYSTEM_LAUNCHER),
        )
        val top = WidgetStateBuilder.selectTopDrainApps(apps)
        assertEquals(3, top.size)
        assertEquals(listOf("App A", "App B", "App C"), top.map { it.appLabel })
        assertEquals(1.0f, top[0].shareFraction, 0.001f)
        assertEquals(0.5f, top[1].shareFraction, 0.001f)
    }

    @Test
    fun `loadSharedTelemetry always reads fresh hardware snapshot over cached repository snapshot`() = runTest {
        val staleSnap = sampleSnapshot(timestampMs = 10_000L).copy(levelPercent = 80)
        val freshSnap = sampleSnapshot(timestampMs = 200_000L).copy(levelPercent = 70)

        val telemetryRepo = mockk<BatteryTelemetryRepository> {
            every { currentSnapshot } returns staleSnap
            every { observeSamples(any()) } returns flowOf(emptyList())
            every { getRecentRingSamples(any()) } returns emptyList()
        }
        val hardwareSource = mockk<BatteryHardwareSource> {
            coEvery { readCurrentSnapshot() } returns freshSnap
        }
        val sessionRepo = mockk<SessionRepository> {
            every { observeHealthSummary() } returns flowOf(mockk(relaxed = true))
            every { observeLatestChargingSession() } returns flowOf(null)
            every { observeLatestDischargeSession() } returns flowOf(null)
            every { observeRecentCompletedDischarges() } returns flowOf(emptyList())
        }
        val usageRepo = mockk<UsageRepository> {
            every { hasUsageAccessPermission() } returns false
        }
        val settingsRepo = mockk<SettingsRepository> {
            every { userPreferences } returns flowOf(UserPreferences())
        }

        val shared = WidgetStateBuilder.loadSharedTelemetry(
            telemetryRepository = telemetryRepo,
            hardwareSource = hardwareSource,
            sessionRepository = sessionRepo,
            usageRepository = usageRepo,
            settingsRepository = settingsRepo,
            nowMs = 200_000L,
        )

        coVerify(exactly = 1) { hardwareSource.readCurrentSnapshot() }
        assertEquals(70, shared.snapshot?.levelPercent)
        assertEquals(200_000L, shared.snapshot?.timestampMs)
    }

    private fun appRow(
        pkg: String,
        label: String,
        estimatedMah: Double,
        fgMs: Long,
        isOutlier: Boolean = false,
        bucket: UsageBucketKind = UsageBucketKind.USER_APP,
    ) = AppUsageDrain(
        epochDay = 20_000L,
        packageName = pkg,
        appLabel = label,
        foregroundMs = fgMs,
        measuredMah = estimatedMah,
        estimatedMah = estimatedMah,
        isOutlier = isOutlier,
        bucketKind = bucket,
    )

    private fun sampleSnapshot(timestampMs: Long) = BatterySnapshot(
        timestampMs = timestampMs,
        levelPercent = 72,
        voltageMv = 4_120,
        rawCurrentUa = 3_000_000L,
        normalizedCurrentUa = 3_000_000L,
        powerMw = 12_360,
        tempDeciC = 340,
        chargeCounterUah = 3_600_000L,
        energyCounterNwh = 0L,
        status = ChargeStatus.CHARGING,
        pluggedType = PluggedType.AC,
        healthCondition = ThermalCondition.GOOD,
        technology = "Li-poly",
        hardwareCycleCount = 100,
        systemChargeTimeRemainingMs = 20 * 60_000L,
        isScreenOn = true,
    )
}
