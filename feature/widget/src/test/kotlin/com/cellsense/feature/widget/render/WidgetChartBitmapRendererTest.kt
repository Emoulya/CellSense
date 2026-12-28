package com.cellsense.feature.widget.render

import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cellsense.feature.widget.model.WidgetSparkPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WidgetChartBitmapRendererTest {

    @Test
    fun `clampSize strictly bounds bitmap dimensions for RemoteViews safety`() {
        val (w, h) = WidgetChartBitmapRenderer.clampSize(5_000, 2_000)
        assertEquals(WidgetChartBitmapRenderer.MAX_WIDTH_PX, w)
        assertEquals(WidgetChartBitmapRenderer.MAX_HEIGHT_PX, h)

        val (minW, minH) = WidgetChartBitmapRenderer.clampSize(0, -10)
        assertEquals(24, minW)
        assertEquals(12, minH)
    }

    @Test
    fun `renderSegmentedGaugeBitmap enforces bounds and handles edge percentages`() {
        val zeroBmp = WidgetChartBitmapRenderer.renderSegmentedGaugeBitmap(
            levelPercent = 0,
            fillColorInt = Color.CYAN,
            trackColorInt = Color.DKGRAY,
            segmentCount = 20,
            isCharging = false,
            widthPx = 1_600,
            heightPx = 400,
        )
        assertEquals(WidgetChartBitmapRenderer.MAX_WIDTH_PX, zeroBmp.width)
        assertEquals(WidgetChartBitmapRenderer.MAX_HEIGHT_PX, zeroBmp.height)

        val fullBmp = WidgetChartBitmapRenderer.renderSegmentedGaugeBitmap(
            levelPercent = 100,
            fillColorInt = Color.YELLOW,
            trackColorInt = Color.DKGRAY,
            segmentCount = 20,
            isCharging = true,
            widthPx = 400,
            heightPx = 24,
        )
        assertEquals(400, fullBmp.width)
        assertEquals(24, fullBmp.height)
    }

    @Test
    fun `renderSparklineBitmap handles empty, single, and multi-point series`() {
        val emptyBmp = WidgetChartBitmapRenderer.renderSparklineBitmap(
            points = emptyList(),
            primaryColorInt = Color.CYAN,
            tempColorInt = Color.YELLOW,
            gridColorInt = Color.GRAY,
            showTempOverlay = true,
            widthPx = 300,
            heightPx = 100,
        )
        assertEquals(300, emptyBmp.width)
        assertEquals(100, emptyBmp.height)

        val points = List(20) { idx ->
            WidgetSparkPoint(
                timestampMs = idx * 60_000L,
                powerWatts = 3f + (idx % 6) * 2f,
                levelPercent = 80 - idx,
                tempCelsius = 30f + idx * 0.3f,
                isCharging = false,
            )
        }
        val chartBmp = WidgetChartBitmapRenderer.renderSparklineBitmap(
            points = points,
            primaryColorInt = Color.CYAN,
            tempColorInt = Color.YELLOW,
            gridColorInt = Color.GRAY,
            showTempOverlay = true,
            widthPx = 600,
            heightPx = 160,
        )
        assertTrue(chartBmp.allocationByteCount <= WidgetChartBitmapRenderer.MAX_WIDTH_PX * WidgetChartBitmapRenderer.MAX_HEIGHT_PX * 4)
    }
}
