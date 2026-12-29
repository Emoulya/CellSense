package com.cellsense.core.data.repository

import app.cash.turbine.test
import com.cellsense.core.database.dao.SessionDao
import com.cellsense.core.database.dao.UsageDao
import com.cellsense.core.database.entity.AppDrainDailyEntity
import com.cellsense.core.database.entity.DailyScreenUsageEntity
import com.cellsense.core.database.entity.DischargeSessionEntity
import com.cellsense.core.domain.repository.ForegroundAppSource
import com.cellsense.core.model.ForegroundUsageSlice
import com.cellsense.core.model.ScreenOnSource
import com.cellsense.core.model.SystemAppForegroundUsage
import com.cellsense.core.model.SystemDailyUsageSummary
import com.cellsense.core.model.UsageBucketKind
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultUsageRepositoryTest {

    @Test
    fun `recordUsageSlices splits measured drain vs charging time and separates standby from launcher`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val today = LocalDate.now().toEpochDay()

        val capturedDaily = slot<List<DailyScreenUsageEntity>>()
        val capturedApps = slot<List<AppDrainDailyEntity>>()

        val usageDao = mockk<UsageDao>(relaxed = true) {
            coEvery { getDailyScreenUsage(today) } returns null
            coEvery { getAppDrainForDay(today) } returns emptyList()
            coEvery { applyUsageBatch(capture(capturedDaily), capture(capturedApps)) } just runs
        }
        val sessionDao = mockk<SessionDao>(relaxed = true) {
            every { observeDischargeSessionsSince(any()) } returns flowOf(emptyList())
        }
        val fgSource = mockk<ForegroundAppSource>(relaxed = true) {
            every { hasUsageAccess() } returns true
        }

        val repo = DefaultUsageRepository(
            usageDao = usageDao,
            sessionDao = sessionDao,
            foregroundAppSource = fgSource,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
        )

        // Interval 1: Discharging on battery
        repo.recordUsageSlices(
            slices = listOf(
                ForegroundUsageSlice(today, "com.tiktok", "TikTok", durationMs = 12_000L, isScreenOn = true, isDrainMeasured = true),
                ForegroundUsageSlice(today, null, null, durationMs = 3_000L, isScreenOn = true, isDrainMeasured = true, isLauncherOrSystemOverlay = true),
            ),
            totalDrainMah = 100.0,
            monitoredDeltaMs = 15_000L,
        )
        // Interval 2: Plugged in charging -> foreground time must still accrue, measuredForegroundMs & drain stay untouched
        repo.recordUsageSlices(
            slices = listOf(
                ForegroundUsageSlice(today, "com.tiktok", "TikTok", durationMs = 60_000L, isScreenOn = true, isDrainMeasured = false),
            ),
            totalDrainMah = 0.0,
            monitoredDeltaMs = 60_000L,
        )
        // Interval 3: Screen-off standby triggers immediate flush and routes to SCREEN_OFF_STANDBY_PKG
        repo.recordUsageSlices(
            slices = listOf(
                ForegroundUsageSlice(today, null, null, durationMs = 30_000L, isScreenOn = false, isDrainMeasured = true),
            ),
            totalDrainMah = 15.0,
            monitoredDeltaMs = 30_000L,
        )

        coVerify(atLeast = 1) { usageDao.applyUsageBatch(any(), any()) }
        val daily = capturedDaily.captured.single()
        assertEquals(75_000L, daily.screenOnMs)
        assertEquals(30_000L, daily.screenOffMs)
        assertEquals(115.0, daily.totalDrainMah, 0.01)
        assertEquals(105_000L, daily.monitoredMs)

        val byPkg = capturedApps.captured.associateBy { it.packageName }
        assertEquals(72_000L, byPkg["com.tiktok"]!!.foregroundMs)
        assertEquals(12_000L, byPkg["com.tiktok"]!!.measuredForegroundMs)
        assertEquals(80.0, byPkg["com.tiktok"]!!.measuredMah, 0.01)

        assertEquals(3_000L, byPkg[DefaultUsageRepository.SYSTEM_LAUNCHER_PKG]!!.foregroundMs)
        assertEquals(20.0, byPkg[DefaultUsageRepository.SYSTEM_LAUNCHER_PKG]!!.measuredMah, 0.01)

        assertEquals(0L, byPkg[DefaultUsageRepository.SCREEN_OFF_STANDBY_PKG]!!.foregroundMs)
        assertEquals(15.0, byPkg[DefaultUsageRepository.SCREEN_OFF_STANDBY_PKG]!!.measuredMah, 0.01)
    }

    @Test
    fun `refreshSystemUsageSnapshot reconciles single screenOn source, detects outliers, and estimates charging-heavy apps`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val today = LocalDate.now().toEpochDay()

        val dbApps = MutableStateFlow(
            listOf(
                AppDrainDailyEntity(today, DefaultUsageRepository.SYSTEM_BACKGROUND_PKG, "System & Background", 11_220_000L, 1_400.0, true, attributionVersion = 1),
                AppDrainDailyEntity(today, "com.mi.android.globallauncher", "POCO Launcher", 1_320_000L, 150.0, false, attributionVersion = 1),
                AppDrainDailyEntity(today, "com.tiktok", "TikTok", 7_200_000L, 600.0, false, measuredForegroundMs = 3_600_000L, attributionVersion = 2),
                // BRImo outlier: 80 mAh recorded inside 60s measured foreground (4,800 mA > 4,000 mA limit)
                AppDrainDailyEntity(today, "id.co.bri.brimo", "BRImo", 60_000L, 80.0, false, measuredForegroundMs = 60_000L, attributionVersion = 2),
            ),
        )
        // DB ticks had HIGHER screenOnMs (25M ms due to lockscreen) than replay (20M ms): must NOT use max()!
        val dbDaily = MutableStateFlow(
            listOf(DailyScreenUsageEntity(today, screenOnMs = 25_000_000L, screenOffMs = 30_000_000L, totalDrainMah = 2_191.0)),
        )

        val usageDao = mockk<UsageDao>(relaxed = true) {
            every { observeDailyScreenUsageSince(any()) } returns dbDaily
            every { observeAppDrainForDay(today) } returns dbApps
            every { observeAppDrainSince(any()) } returns dbApps
            coEvery { getDailyScreenUsage(today) } returns dbDaily.value.single()
            coEvery { getAppDrainForDay(today) } returns dbApps.value
        }
        val sessionDao = mockk<SessionDao>(relaxed = true) {
            // Global screen-on rate = 600 mAh / 2h = 300 mA
            every { observeDischargeSessionsSince(any()) } returns flowOf(
                listOf(
                    DischargeSessionEntity(
                        id = 1L,
                        startTimeMs = 1_000L,
                        endTimeMs = 7_201_000L,
                        startLevelPct = 90,
                        endLevelPct = 78,
                        usedMah = 700.0,
                        avgTempC = 34.0,
                        maxTempC = 36.0,
                        screenOnDurationMs = 7_200_000L,
                        screenOnUsedMah = 600.0,
                        screenOnDropPct = 10,
                        screenOffDurationMs = 3_600_000L,
                        screenOffUsedMah = 100.0,
                        screenOffDropPct = 2,
                        isOngoing = false,
                    ),
                ),
            )
        }

        val sysSummary = SystemDailyUsageSummary(
            epochDay = today,
            screenOnMs = 20_000_000L,
            apps = listOf(
                // Used heavily while charging (measuredForegroundMs == 0L < 5m threshold -> uses 300 mA global rate!)
                SystemAppForegroundUsage("com.shinigami.scans", "Shinigami Scans", 7_200_000L, launchCount = 3, lastUsedMs = 999_000L),
                // Used 2h total (1h on battery = 600 mAh -> 600 mA rate -> est. 1,200 mAh)
                SystemAppForegroundUsage("com.tiktok", "TikTok", 7_200_000L, launchCount = 5, lastUsedMs = 1_500_000L),
                SystemAppForegroundUsage("id.co.bri.brimo", "BRImo", 60_000L, launchCount = 1, lastUsedMs = 500_000L),
            ),
            launcherScreenOnMs = 5_540_000L,
            unattributedScreenOnMs = 0L,
        )
        val fgSource = mockk<ForegroundAppSource>(relaxed = true) {
            every { hasUsageAccess() } returns true
            coEvery { querySystemUsageForDays(any()) } returns mapOf(today to sysSummary)
        }

        val repo = DefaultUsageRepository(
            usageDao = usageDao,
            sessionDao = sessionDao,
            foregroundAppSource = fgSource,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
        )

        repo.refreshSystemUsageSnapshot(days = 7)

        // Single screenOnMs source uses SYSTEM_EVENTS (20M), NOT max(25M, 20M)
        repo.observeDailyScreenUsage(7).test {
            val todayUsage = awaitItem().last()
            assertEquals(20_000_000L, todayUsage.screenOnMs)
            assertEquals(ScreenOnSource.SYSTEM_EVENTS, todayUsage.screenOnSource)
            cancelAndIgnoreRemainingEvents()
        }

        repo.observeAppUsageBreakdownForDay(today).test {
            val apps = awaitItem()
            val byPkg = apps.associateBy { it.packageName }

            // Shinigami Scans (2h foreground, 0h measured on battery): estimated via 300 mA global rate -> 600 mAh Est.
            val scans = byPkg["com.shinigami.scans"]!!
            assertTrue(scans.isEstimated)
            assertFalse(scans.isOutlier)
            assertEquals(600.0, scans.estimatedMah, 0.5)

            // TikTok (2h foreground, 1h measured = 600 mAh): 600 mA rate -> 1,200 mAh Est.
            val tiktok = byPkg["com.tiktok"]!!
            assertTrue(tiktok.isEstimated)
            assertEquals(600.0, tiktok.measuredMah, 0.01)
            assertEquals(1_200.0, tiktok.estimatedMah, 0.5)

            // BRImo outlier flagged while preserving measuredMah for honest display
            val brimo = byPkg["id.co.bri.brimo"]!!
            assertTrue(brimo.isOutlier)
            assertEquals(80.0, brimo.estimatedMah, 0.01)

            // Legacy launcher/system folded to Screen-off Standby vs interactive System & Launcher
            assertTrue("com.mi.android.globallauncher" !in byPkg)
            val standby = byPkg[DefaultUsageRepository.SCREEN_OFF_STANDBY_PKG]!!
            assertEquals(UsageBucketKind.SCREEN_OFF_STANDBY, standby.bucketKind)
            assertEquals(0L, standby.foregroundMs)
            assertEquals(1_550.0, standby.measuredMah, 0.01)

            val launcher = byPkg[DefaultUsageRepository.SYSTEM_LAUNCHER_PKG]!!
            assertEquals(UsageBucketKind.SYSTEM_LAUNCHER, launcher.bucketKind)
            assertEquals(5_540_000L, launcher.foregroundMs)

            // Strict foreground sum invariant: userApps + launcher == sysSummary.screenOnMs
            val totalScreenMs = apps.sumOf { it.foregroundMs }
            assertEquals(sysSummary.screenOnMs, totalScreenMs)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `observeAppUsageHistory builds 7-day history with device averages and folds legacy standby`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val today = LocalDate.now().toEpochDay()
        val twoDaysAgo = today - 2L

        val dbApps = listOf(
            // Today user app: 2h total (1h measured = 500 mAh)
            AppDrainDailyEntity(
                epochDay = today,
                packageName = "com.google.android.youtube",
                appLabel = "YouTube",
                foregroundMs = 7_200_000L,
                measuredMah = 500.0,
                isSystemOrBackground = false,
                measuredForegroundMs = 3_600_000L,
                launchCount = 6,
                lastUsedMs = 1_500_000L,
                attributionVersion = 2,
            ),
            // Two days ago (not re-summarized by OS events -> read straight from Room)
            AppDrainDailyEntity(
                epochDay = twoDaysAgo,
                packageName = "com.google.android.youtube",
                appLabel = "YouTube",
                foregroundMs = 1_800_000L,
                measuredMah = 150.0,
                isSystemOrBackground = false,
                measuredForegroundMs = 1_800_000L,
                launchCount = 2,
                lastUsedMs = 900_000L,
                attributionVersion = 2,
            ),
            // Legacy v1 background bucket on twoDaysAgo
            AppDrainDailyEntity(
                epochDay = twoDaysAgo,
                packageName = DefaultUsageRepository.SYSTEM_BACKGROUND_PKG,
                appLabel = "System & Background",
                foregroundMs = 5_000L,
                measuredMah = 120.0,
                isSystemOrBackground = true,
                attributionVersion = 1,
            ),
        )
        val dbDaily = listOf(
            DailyScreenUsageEntity(twoDaysAgo, screenOnMs = 10_000_000L, screenOffMs = 20_000_000L, totalDrainMah = 900.0, screenOnSource = ScreenOnSource.SYSTEM_EVENTS.code),
            DailyScreenUsageEntity(today, screenOnMs = 14_400_000L, screenOffMs = 18_000_000L, totalDrainMah = 1_200.0, screenOnSource = ScreenOnSource.SYSTEM_EVENTS.code),
        )

        val usageDao = mockk<UsageDao>(relaxed = true) {
            every { observeDailyScreenUsageSince(any()) } returns flowOf(dbDaily)
            every { observeAppDrainForPackage("com.google.android.youtube", any()) } returns flowOf(
                dbApps.filter { it.packageName == "com.google.android.youtube" },
            )
            every { observeAppDrainSince(any()) } returns flowOf(dbApps)
        }
        val sessionDao = mockk<SessionDao>(relaxed = true) {
            // Global screen-on avg = 600 mAh / 2h = 300 mA; screen-off avg = 100 mAh / 2h = 50 mA
            every { observeDischargeSessionsSince(any()) } returns flowOf(
                listOf(
                    DischargeSessionEntity(
                        id = 1L,
                        startTimeMs = 1_000L,
                        endTimeMs = 14_401_000L,
                        startLevelPct = 90,
                        endLevelPct = 76,
                        usedMah = 700.0,
                        avgTempC = 33.0,
                        maxTempC = 35.0,
                        screenOnDurationMs = 7_200_000L,
                        screenOnUsedMah = 600.0,
                        screenOnDropPct = 12,
                        screenOffDurationMs = 7_200_000L,
                        screenOffUsedMah = 100.0,
                        screenOffDropPct = 2,
                        isOngoing = false,
                    ),
                ),
            )
        }
        val fgSource = mockk<ForegroundAppSource>(relaxed = true) {
            every { hasUsageAccess() } returns true
        }

        val repo = DefaultUsageRepository(
            usageDao = usageDao,
            sessionDao = sessionDao,
            foregroundAppSource = fgSource,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
        )

        repo.observeAppUsageHistory("com.google.android.youtube", days = 7).test {
            val history = awaitItem()
            assertEquals("YouTube", history.appLabel)
            assertEquals(UsageBucketKind.USER_APP, history.bucketKind)
            assertEquals(7, history.days.size)
            assertEquals(300.0, history.deviceScreenOnAvgMa!!, 0.5)
            assertEquals(50.0, history.deviceScreenOffAvgMa!!, 0.5)

            // 7-day summary: 2.5h foreground, 1.5h measured = 650 mAh -> 433.3 mA rate -> ~1083 mAh
            val summary = history.sevenDaySummary!!
            assertEquals(9_000_000L, summary.foregroundMs)
            assertEquals(8, summary.launchCount)
            assertTrue(summary.isEstimated)
            assertEquals(1083.3, summary.estimatedMah, 1.0)
            assertEquals(1_500_000L, summary.lastUsedMs)
            cancelAndIgnoreRemainingEvents()
        }

        repo.observeAppUsageHistory(DefaultUsageRepository.SCREEN_OFF_STANDBY_PKG, days = 7).test {
            val standbyHistory = awaitItem()
            assertEquals(UsageBucketKind.SCREEN_OFF_STANDBY, standbyHistory.bucketKind)
            val twoDaysAgoEntry = standbyHistory.days.first { it.epochDay == twoDaysAgo }
            assertEquals(120.0, twoDaysAgoEntry.appUsage!!.measuredMah, 0.01)
            assertEquals(0L, twoDaysAgoEntry.appUsage!!.foregroundMs)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `day reconciled before midnight is re-queried next day, finalized to code 2, and immune to live screenOn overwrites`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        var clockDay = 20_500L
        val dailyStore = HashMap<Long, DailyScreenUsageEntity>()
        val appStore = HashMap<Long, MutableList<AppDrainDailyEntity>>()
        val queriedBatches = mutableListOf<List<Long>>()

        val usageDao = mockk<UsageDao>(relaxed = true) {
            coEvery { getDailyScreenUsage(any()) } answers { dailyStore[firstArg()] }
            coEvery { getAppDrainForDay(any()) } answers { appStore[firstArg()].orEmpty() }
            coEvery { reconcileDay(any(), any(), any()) } answers {
                val daily = firstArg<DailyScreenUsageEntity>()
                val upserts = secondArg<List<AppDrainDailyEntity>>()
                dailyStore[daily.epochDay] = daily
                appStore[daily.epochDay] = upserts.toMutableList()
            }
            coEvery { applyUsageBatch(any(), any()) } answers {
                val dailyList = firstArg<List<DailyScreenUsageEntity>>()
                val appList = secondArg<List<AppDrainDailyEntity>>()
                dailyList.forEach { dailyStore[it.epochDay] = it }
                appList.groupBy { it.epochDay }.forEach { (day, list) ->
                    appStore[day] = list.toMutableList()
                }
            }
        }
        val sessionDao = mockk<SessionDao>(relaxed = true) {
            every { observeDischargeSessionsSince(any()) } returns flowOf(emptyList())
        }
        val fgSource = mockk<ForegroundAppSource>(relaxed = true) {
            every { hasUsageAccess() } returns true
            coEvery { querySystemUsageForDays(any()) } answers {
                val days = firstArg<List<Long>>()
                queriedBatches += days
                days.associateWith { d ->
                    SystemDailyUsageSummary(
                        epochDay = d,
                        screenOnMs = if (clockDay == 20_500L) 3_600_000L else 7_200_000L,
                        apps = listOf(SystemAppForegroundUsage("com.app", "App", if (clockDay == 20_500L) 3_600_000L else 7_200_000L)),
                    )
                }
            }
        }

        val repo = DefaultUsageRepository(
            usageDao = usageDao,
            sessionDao = sessionDao,
            foregroundAppSource = fgSource,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
            epochDayProvider = { clockDay },
        )

        // 18:00 on day 20_500 -> stays open with screenOnSource = 1
        repo.refreshSystemUsageSnapshot(days = 7)
        assertEquals(ScreenOnSource.SYSTEM_EVENTS.code, dailyStore[20_500L]?.screenOnSource)
        assertEquals(3_600_000L, dailyStore[20_500L]?.screenOnMs)

        // Live flush on day 20_500 while screenOnSource = 1 must NOT add delta.screenOnMs onto 3_600_000L
        repo.recordUsageSlices(
            slices = listOf(ForegroundUsageSlice(20_500L, "com.app", "App", durationMs = 60_000L, isScreenOn = true, isDrainMeasured = true)),
            totalDrainMah = 10.0,
            monitoredDeltaMs = 60_000L,
        )
        repo.flushUsageBuffer()
        assertEquals(3_600_000L, dailyStore[20_500L]?.screenOnMs)

        // Clock advances past midnight to 20_501 -> day 20_500 MUST be re-queried and finalized to code 2
        clockDay = 20_501L
        repo.refreshSystemUsageSnapshot(days = 7)
        assertTrue(queriedBatches.last().contains(20_500L))
        assertEquals(ScreenOnSource.FINALIZED_SYSTEM_EVENTS_CODE, dailyStore[20_500L]?.screenOnSource)
        assertEquals(7_200_000L, dailyStore[20_500L]?.screenOnMs)
        assertEquals(ScreenOnSource.SYSTEM_EVENTS, ScreenOnSource.fromCode(ScreenOnSource.FINALIZED_SYSTEM_EVENTS_CODE))

        // Second refresh on 20_501 skips finalized 20_500
        repo.refreshSystemUsageSnapshot(days = 7)
        assertFalse(queriedBatches.last().contains(20_500L))
    }

    @Test
    fun `empty closed day is cached after first query and failed flush preserves pending deltas`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val today = 20_600L
        val emptyYesterday = today - 1L
        val dailyStore = HashMap<Long, DailyScreenUsageEntity>()
        val appStore = HashMap<Long, MutableList<AppDrainDailyEntity>>()
        val queriedDays = mutableListOf<List<Long>>()
        var failFlush = true

        val usageDao = mockk<UsageDao>(relaxed = true) {
            coEvery { getDailyScreenUsage(any()) } answers { dailyStore[firstArg()] }
            coEvery { getAppDrainForDay(any()) } answers { appStore[firstArg()].orEmpty() }
            coEvery { applyUsageBatch(any(), any()) } answers {
                if (failFlush) throw IllegalStateException("Storage busy")
                val dailyList = firstArg<List<DailyScreenUsageEntity>>()
                val appList = secondArg<List<AppDrainDailyEntity>>()
                dailyList.forEach { dailyStore[it.epochDay] = it }
                appList.groupBy { it.epochDay }.forEach { (day, list) ->
                    appStore[day] = list.toMutableList()
                }
            }
        }
        val sessionDao = mockk<SessionDao>(relaxed = true) {
            every { observeDischargeSessionsSince(any()) } returns flowOf(emptyList())
        }
        val fgSource = mockk<ForegroundAppSource>(relaxed = true) {
            every { hasUsageAccess() } returns true
            coEvery { querySystemUsageForDays(any()) } answers {
                val batch = firstArg<List<Long>>()
                queriedDays += batch
                mapOf(
                    emptyYesterday to SystemDailyUsageSummary(epochDay = emptyYesterday, screenOnMs = 0L, apps = emptyList()),
                    today to SystemDailyUsageSummary(epochDay = today, screenOnMs = 60_000L, apps = emptyList()),
                ).filterKeys { it in batch }
            }
        }

        val repo = DefaultUsageRepository(
            usageDao = usageDao,
            sessionDao = sessionDao,
            foregroundAppSource = fgSource,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
            epochDayProvider = { today },
        )

        repo.refreshSystemUsageSnapshot(days = 7)
        assertTrue(queriedDays.last().contains(emptyYesterday))

        repo.refreshSystemUsageSnapshot(days = 7)
        assertFalse(queriedDays.last().contains(emptyYesterday))

        // Failed flush restores deltas so retry writes full accumulated amount
        repo.recordUsageSlices(
            slices = listOf(ForegroundUsageSlice(today, "com.app", "App", durationMs = 120_000L, isScreenOn = true, isDrainMeasured = true)),
            totalDrainMah = 25.0,
            monitoredDeltaMs = 120_000L,
        )
        assertTrue(runCatching { repo.flushUsageBuffer() }.isFailure)
        assertEquals(null, dailyStore[today])

        failFlush = false
        repo.flushUsageBuffer()
        assertEquals(25.0, dailyStore[today]!!.totalDrainMah, 0.01)
        assertEquals(120_000L, appStore[today]!!.first { it.packageName == "com.app" }.foregroundMs)
    }
}
