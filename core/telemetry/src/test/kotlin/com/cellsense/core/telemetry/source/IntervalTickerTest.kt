package com.cellsense.core.telemetry.source

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class IntervalTickerTest {

    @Test
    fun `shrinking sampling interval cancels pending 60s sleep immediately`() = runTest {
        val intervalFlow = MutableStateFlow(60_000L)
        var ticks = 0
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            createIntervalTickFlow(intervalFlow).collect { ticks += 1 }
        }

        // Mid-sleep (10s into a 60s delay): zero ticks yet
        testScheduler.advanceTimeBy(10_000L)
        testScheduler.runCurrent()
        assertEquals(0, ticks)

        // Switching to 1s (UI opened) cancels old 60s timer immediately and fires tick at 10s
        intervalFlow.value = 1_000L
        testScheduler.runCurrent()
        assertEquals(1, ticks)

        testScheduler.advanceTimeBy(2_000L)
        testScheduler.runCurrent()
        assertEquals(3, ticks)

        job.cancel()
    }
}
