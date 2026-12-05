package com.cellsense.core.data.repository

import app.cash.turbine.test
import com.cellsense.core.database.dao.UsageDao
import com.cellsense.core.database.entity.AppDrainDailyEntity
import com.cellsense.core.database.entity.DailyScreenUsageEntity
import com.cellsense.core.domain.repository.ForegroundAppSource
import com.cellsense.core.model.ForegroundUsageSlice
import com.cellsense.core.model.SystemAppForegroundUsage
import com.cellsense.core.model.SystemDailyUsageSummary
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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultUsageRepositoryTest {

    @Test
    fun `recordUsageSlices distributes drain proportionally and flushes batch cleanly`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val today = LocalDate.now().toEpochDay()

        val capturedDaily = slot<List<DailyScreenUsageEntity>>()
        val capturedApps = slot<List<AppDrainDailyEntity>>()

        val usageDao = mockk<UsageDao>(relaxed = true) {
            coEvery { getDailyScreenUsage(today) } returns null
            coEvery { getAppDrainForDay(today) } returns emptyList()
            coEvery { applyUsageBatch(capture(capturedDaily), capture(capturedApps)) } just runs
        }
        val fgSource = mockk<ForegroundAppSource>(relaxed = true) {
            every { hasUsageAccess() } returns true
        }

        val repo = DefaultUsageRepository(
            usageDao = usageDao,
            foregroundAppSource = fgSource,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
        )

        repo.recordUsageSlices(
            slices = listOf(
                ForegroundUsageSlice(today, "com.tiktok", "TikTok", durationMs = 12_000L, isScreenOn = true),
                ForegroundUsageSlice(today, "com.cellsense.app", "CellSense", durationMs = 3_000L, isScreenOn = true),
            ),
            totalDrainMah = 100.0,
        )
        repo.flushUsageBuffer()

        coVerify(exactly = 1) { usageDao.applyUsageBatch(any(), any()) }
        assertEquals(15_000L, capturedDaily.captured.single().screenOnMs)
        assertEquals(100.0, capturedDaily.captured.single().totalDrainMah, 0.01)

        val byPkg = capturedApps.captured.associateBy { it.packageName }
        assertEquals(80.0, byPkg["com.tiktok"]!!.measuredMah, 0.01)
        assertEquals(20.0, byPkg["com.cellsense.app"]!!.measuredMah, 0.01)
    }

    @Test
    fun `refreshSystemUsageSnapshot reconciles system foreground time with measured mAh and caps stale system bloat`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val today = LocalDate.now().toEpochDay()

        val staleDbApps = MutableStateFlow(
            listOf(
                AppDrainDailyEntity(today, DefaultUsageRepository.SYSTEM_BACKGROUND_PKG, "System & Background", 11_220_000L, 1_400.0, true),
                AppDrainDailyEntity(today, "com.mi.android.globallauncher", "POCO Launcher", 1_320_000L, 150.0, false),
                AppDrainDailyEntity(today, "com.tiktok", "TikTok", 1_020_000L, 156.0, false),
            ),
        )
        val dbDaily = MutableStateFlow(
            listOf(DailyScreenUsageEntity(today, screenOnMs = 17_580_000L, screenOffMs = 0L, totalDrainMah = 1_706.0)),
        )

        val usageDao = mockk<UsageDao>(relaxed = true) {
            every { observeDailyScreenUsageSince(any()) } returns dbDaily
            every { observeAppDrainSince(any()) } returns staleDbApps
        }

        val sysSummary = SystemDailyUsageSummary(
            epochDay = today,
            screenOnMs = 20_000_000L,
            apps = listOf(
                SystemAppForegroundUsage("com.shinigami.scans", "Shinigami Scans", 8_280_000L),
                SystemAppForegroundUsage("com.tiktok", "TikTok", 8_160_000L),
            ),
        )
        val fgSource = mockk<ForegroundAppSource>(relaxed = true) {
            every { hasUsageAccess() } returns true
            coEvery { querySystemUsageForDays(any()) } returns mapOf(today to sysSummary)
        }

        val repo = DefaultUsageRepository(
            usageDao = usageDao,
            foregroundAppSource = fgSource,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
        )

        repo.refreshSystemUsageSnapshot(days = 7)

        repo.observeAppUsageBreakdownForDay(today).test {
            val apps = awaitItem()
            val byPkg = apps.associateBy { it.packageName }

            // Unmonitored Shinigami Scans gets system time & 0.0 measured mAh
            assertEquals(8_280_000L, byPkg["com.shinigami.scans"]!!.foregroundMs)
            assertEquals(0.0, byPkg["com.shinigami.scans"]!!.measuredMah, 0.01)

            // Monitored TikTok gets system time + sensor mAh
            assertEquals(8_160_000L, byPkg["com.tiktok"]!!.foregroundMs)
            assertEquals(156.0, byPkg["com.tiktok"]!!.measuredMah, 0.01)

            // Stale launcher folded cleanly & System & Background unattributed time reflects true remainder
            assertTrue("com.mi.android.globallauncher" !in byPkg)
            val system = byPkg[DefaultUsageRepository.SYSTEM_BACKGROUND_PKG]!!
            assertEquals(20_000_000L - (8_280_000L + 8_160_000L), system.foregroundMs)
            assertEquals(1_550.0, system.measuredMah, 0.01)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
