package com.cellsense.core.common.math

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LttbDownsamplerTest {

    @Test
    fun `preserves endpoints and caps point count at threshold`() {
        val input = (0..999).map { idx ->
            val y = if (idx == 420) 999.0 else (idx % 20).toDouble()
            LttbDownsampler.Point(idx.toDouble(), y)
        }
        val output = LttbDownsampler.downsample(
            items = input,
            threshold = 100,
            xSelector = { it.x },
            ySelector = { it.y },
        )
        assertEquals(100, output.size)
        assertEquals(input.first(), output.first())
        assertEquals(input.last(), output.last())
        assertTrue(output.any { it.y == 999.0 })
    }
}
