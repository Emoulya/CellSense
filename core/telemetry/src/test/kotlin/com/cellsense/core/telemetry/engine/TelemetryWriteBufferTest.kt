package com.cellsense.core.telemetry.engine

import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.PluggedType
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.ThermalCondition
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryWriteBufferTest {

    private fun snapshot(
        ts: Long,
        level: Int = 70,
        status: ChargeStatus = ChargeStatus.DISCHARGING,
        isScreenOn: Boolean = true,
    ) = BatterySnapshot(
        timestampMs = ts,
        levelPercent = level,
        voltageMv = 3_950,
        rawCurrentUa = -500_000L,
        normalizedCurrentUa = -500_000L,
        powerMw = -1_975,
        tempDeciC = 320,
        chargeCounterUah = 3_100_000L,
        energyCounterNwh = 0L,
        status = status,
        pluggedType = if (status == ChargeStatus.CHARGING) PluggedType.AC else PluggedType.NONE,
        healthCondition = ThermalCondition.GOOD,
        technology = "Li-poly",
        hardwareCycleCount = null,
        systemChargeTimeRemainingMs = null,
        isScreenOn = isScreenOn,
    )

    @Test
    fun `deduplicates 1-second ticks under 4s, flushes at 12-item threshold, and drains on flush()`() = runTest {
        val persisted = mutableListOf<TelemetrySample>()
        val repo = mockk<BatteryTelemetryRepository>(relaxed = true) {
            coEvery { persistSamples(any()) } answers {
                persisted += firstArg<List<TelemetrySample>>()
            }
        }
        val buffer = TelemetryWriteBuffer(repo)
        val base = System.currentTimeMillis()

        // Feed t=0 (flushes immediately because initial lastFlushTimeMs=0 -> delta >= 30s),
        // then feed 19 identical 1s ticks (+1s..+19s) -> dedup keeps +1, +5, +9, +13, +17 (5 buffered).
        for (sec in 0 until 20) {
            buffer.append(snapshot(ts = base + sec * 1_000L), forceFlush = false)
        }
        assertEquals(1, persisted.size)

        buffer.flush()
        assertEquals(6, persisted.size)
        assertEquals(
            listOf(base, base + 1_000L, base + 5_000L, base + 9_000L, base + 13_000L, base + 17_000L),
            persisted.map { it.timestampMs },
        )

        // flush() reset lastFlushTimeMs ~ System.currentTimeMillis(), so timestamps +1..+12s stay within 30s window
        val changeBase = System.currentTimeMillis()
        persisted.clear()
        for (i in 1..11) {
            buffer.append(snapshot(ts = changeBase + i * 1_000L, level = 70 - i), forceFlush = false)
        }
        assertEquals(0, persisted.size)

        buffer.append(snapshot(ts = changeBase + 12_000L, level = 58), forceFlush = false)
        assertEquals(12, persisted.size)
    }

    @Test
    fun `failed persist re-queues samples cleanly and succeeds on subsequent flush`() = runTest {
        var shouldFail = true
        val persisted = mutableListOf<TelemetrySample>()
        val repo = mockk<BatteryTelemetryRepository>(relaxed = true) {
            coEvery { persistSamples(any()) } answers {
                if (shouldFail) {
                    throw IllegalStateException("Disk full")
                }
                persisted += firstArg<List<TelemetrySample>>()
            }
        }
        val buffer = TelemetryWriteBuffer(repo)
        val t0 = System.currentTimeMillis()

        val firstThrew = runCatching {
            buffer.append(snapshot(ts = t0, level = 80), forceFlush = true)
        }.isFailure
        assertTrue(firstThrew)
        assertEquals(0, persisted.size)

        shouldFail = false
        buffer.append(snapshot(ts = t0 + 5_000L, level = 79), forceFlush = true)
        assertEquals(listOf(t0, t0 + 5_000L), persisted.map { it.timestampMs })
    }
}
