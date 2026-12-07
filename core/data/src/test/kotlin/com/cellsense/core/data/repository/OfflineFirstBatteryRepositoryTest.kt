package com.cellsense.core.data.repository

import app.cash.turbine.test
import com.cellsense.core.database.dao.TelemetryDao
import com.cellsense.core.database.entity.TelemetrySampleEntity
import com.cellsense.core.domain.repository.BatteryHardwareSource
import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.usecase.ObserveDischargeDetailUseCase
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.DischargeSession
import com.cellsense.core.model.HistoryRange
import com.cellsense.core.model.PluggedType
import com.cellsense.core.model.ThermalCondition
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OfflineFirstBatteryRepositoryTest {

    private fun entity(
        timestampMs: Long,
        level: Int,
        powerMw: Int,
    ) = TelemetrySampleEntity(
        id = timestampMs,
        timestampMs = timestampMs,
        levelPercent = level,
        voltageMv = 3_950,
        currentUa = -500_000L,
        powerMw = powerMw,
        tempDeciC = 320,
        statusName = ChargeStatus.DISCHARGING.name,
        isScreenOn = true,
        resolutionTier = 0,
    )

    @Test
    fun `observeHistorySamples uses DB samples with LTTB variance preservation without re-emitting on 1s ring ticks`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val now = System.currentTimeMillis()
        val liveFlow = MutableStateFlow(
            BatterySnapshot(
                timestampMs = now,
                levelPercent = 64,
                voltageMv = 3_980,
                rawCurrentUa = -650_000L,
                normalizedCurrentUa = -650_000L,
                powerMw = -2_587,
                tempDeciC = 335,
                chargeCounterUah = 3_100_000L,
                energyCounterNwh = 0L,
                status = ChargeStatus.DISCHARGING,
                pluggedType = PluggedType.NONE,
                healthCondition = ThermalCondition.GOOD,
                technology = "Li-poly",
                hardwareCycleCount = 100,
                systemChargeTimeRemainingMs = null,
                isScreenOn = true,
            ),
        )
        val dbEntities = (0..260).map { i ->
            val ts = now - (265 - i) * 60_000L
            // Inject a steep dip at index 130 so genuine Y-variance LTTB retains it
            val level = if (i == 130) 20 else 80 - (i / 20)
            entity(timestampMs = ts, level = level, powerMw = if (i == 130) 14_000 else 2_000)
        }

        val hardware = mockk<BatteryHardwareSource> {
            every { observeLiveSnapshots(any()) } returns liveFlow
        }
        val dao = mockk<TelemetryDao> {
            every { observeSamplesSince(any(), maxTier = 2) } returns flowOf(dbEntities)
        }

        val repo = OfflineFirstBatteryRepository(
            hardwareSource = hardware,
            telemetryDao = dao,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
            applicationScope = TestScope(dispatcher),
        )

        repo.liveSnapshot.test {
            awaitItem()
            repo.observeHistorySamples(HistoryRange.SEVEN_DAYS).test {
                val samples = awaitItem()
                assertTrue("LTTB should preserve anomalous 20% dip", samples.any { it.levelPercent == 20 })
                // Emitting a new 1s live sample MUST NOT re-trigger 7-day History LTTB rebuild
                liveFlow.value = liveFlow.value.copy(timestampMs = now + 1_000L)
                expectNoEvents()
                cancelAndIgnoreRemainingEvents()
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `observeSamples emits immediately on coarse 6h window and throttles 1s live ticks to 15s`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val now = System.currentTimeMillis()
        val liveFlow = MutableStateFlow(
            BatterySnapshot(
                timestampMs = now,
                levelPercent = 64,
                voltageMv = 3_980,
                rawCurrentUa = -650_000L,
                normalizedCurrentUa = -650_000L,
                powerMw = -2_587,
                tempDeciC = 335,
                chargeCounterUah = 3_100_000L,
                energyCounterNwh = 0L,
                status = ChargeStatus.DISCHARGING,
                pluggedType = PluggedType.NONE,
                healthCondition = ThermalCondition.GOOD,
                technology = "Li-poly",
                hardwareCycleCount = 100,
                systemChargeTimeRemainingMs = null,
                isScreenOn = true,
            ),
        )
        val hardware = mockk<BatteryHardwareSource> {
            every { observeLiveSnapshots(any()) } returns liveFlow
        }
        val dao = mockk<TelemetryDao> {
            every { observeSamplesSince(any(), maxTier = 1) } returns flowOf(emptyList())
        }
        val repo = OfflineFirstBatteryRepository(
            hardwareSource = hardware,
            telemetryDao = dao,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
            applicationScope = TestScope(dispatcher),
        )

        repo.liveSnapshot.test {
            awaitItem()
            repo.observeSamples(com.cellsense.core.model.TimeRange.SIX_HOURS).test {
                val first = awaitItem()
                assertTrue("First 6h window emission must arrive immediately", first.any { it.timestampMs == now })
                liveFlow.value = liveFlow.value.copy(timestampMs = now + 1_000L)
                testScheduler.advanceTimeBy(1_000L)
                expectNoEvents()
                testScheduler.advanceTimeBy(15_000L)
                val second = awaitItem()
                assertTrue("Latest throttled sample arrives after 15s", second.any { it.timestampMs == now + 1_000L })
                cancelAndIgnoreRemainingEvents()
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `ObserveDischargeDetailUseCase queries full session span even longer than 6 hours`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val endMs = System.currentTimeMillis()
        val startMs = endMs - 10 * 3_600_000L // 10-hour session (> 6h)
        val session = DischargeSession(
            id = 42L,
            startTimeMs = startMs,
            endTimeMs = endMs,
            startLevelPct = 95,
            endLevelPct = 60,
            usedMah = 1_750.0,
            avgTempC = 31.5,
            maxTempC = 35.0,
            screenOnDurationMs = 2 * 3_600_000L,
            screenOnUsedMah = 1_200.0,
            screenOnDropPct = 24,
            screenOffDurationMs = 8 * 3_600_000L,
            screenOffUsedMah = 550.0,
            screenOffDropPct = 11,
            isOngoing = false,
        )

        val sessionRepo = mockk<SessionRepository> {
            every { observeDischargeSession(42L) } returns flowOf(session)
        }
        val dao = mockk<TelemetryDao> {
            every { observeSamplesInRange(startMs, endMs) } returns flowOf(
                listOf(entity(startMs + 60_000L, level = 94, powerMw = 3_000)),
            )
        }
        val hardware = mockk<BatteryHardwareSource> {
            every { observeLiveSnapshots(any()) } returns MutableStateFlow(
                BatterySnapshot(
                    timestampMs = endMs,
                    levelPercent = 60,
                    voltageMv = 3_880,
                    rawCurrentUa = -400_000L,
                    normalizedCurrentUa = -400_000L,
                    powerMw = -1_552,
                    tempDeciC = 310,
                    chargeCounterUah = 2_800_000L,
                    energyCounterNwh = 0L,
                    status = ChargeStatus.DISCHARGING,
                    pluggedType = PluggedType.NONE,
                    healthCondition = ThermalCondition.GOOD,
                    technology = "Li-poly",
                    hardwareCycleCount = 100,
                    systemChargeTimeRemainingMs = null,
                    isScreenOn = true,
                ),
            )
        }
        val telemetryRepo = OfflineFirstBatteryRepository(
            hardwareSource = hardware,
            telemetryDao = dao,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
            applicationScope = TestScope(dispatcher),
        )

        val useCase = ObserveDischargeDetailUseCase(sessionRepo, telemetryRepo)
        useCase(42L).test {
            val detail = awaitItem()
            assertEquals(42L, detail.session?.id)
            assertEquals(1, detail.samples.size)
            cancelAndIgnoreRemainingEvents()
        }
        verify { dao.observeSamplesInRange(startMs, endMs) }
    }
}
