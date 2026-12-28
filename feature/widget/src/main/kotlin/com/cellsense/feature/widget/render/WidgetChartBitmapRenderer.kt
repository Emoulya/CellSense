package com.cellsense.feature.widget.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import com.cellsense.feature.widget.model.WidgetSparkPoint
import kotlin.math.max
import kotlin.math.min

/**
 * Renders tightly bounded offscreen Bitmaps for Glance widgets so RemoteViews memory
 * stays well below Android IPC limits while preserving CellSense's visual DNA.
 */
object WidgetChartBitmapRenderer {

    const val MAX_WIDTH_PX = 960
    const val MAX_HEIGHT_PX = 320

    fun clampSize(widthPx: Int, heightPx: Int): Pair<Int, Int> {
        val safeW = widthPx.coerceIn(24, MAX_WIDTH_PX)
        val safeH = heightPx.coerceIn(12, MAX_HEIGHT_PX)
        return safeW to safeH
    }

    fun renderSegmentedGaugeBitmap(
        levelPercent: Int,
        fillColorInt: Int,
        trackColorInt: Int,
        segmentCount: Int,
        isCharging: Boolean,
        widthPx: Int,
        heightPx: Int,
    ): Bitmap {
        val (safeW, safeH) = clampSize(widthPx, heightPx)
        val bitmap = createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val count = segmentCount.coerceIn(6, 20)
        val gap = (safeW * 0.012f).coerceIn(3f, 10f)
        val segW = ((safeW - gap * (count - 1)) / count).coerceAtLeast(2f)
        val radius = (safeH * 0.22f).coerceIn(2f, 8f)
        val clampedLevel = levelPercent.coerceIn(0, 100).toFloat()
        val pctPerSeg = 100f / count
        val frontierIndex = (clampedLevel / pctPerSeg).toInt().coerceIn(0, count - 1)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val rect = RectF()
        val clipPath = Path()

        for (index in 0 until count) {
            val left = index * (segW + gap)
            rect.set(left, 0f, left + segW, safeH.toFloat())
            paint.color = trackColorInt
            canvas.drawRoundRect(rect, radius, radius, paint)

            val segStart = index * pctPerSeg
            val fraction = ((clampedLevel - segStart) / pctPerSeg).coerceIn(0f, 1f)

            if (isCharging && index == frontierIndex && clampedLevel < 99.5f && fraction < 0.999f) {
                paint.color = ColorUtils.setAlphaComponent(fillColorInt, 56)
                canvas.drawRoundRect(rect, radius, radius, paint)
            }

            if (fraction > 0f) {
                paint.color = fillColorInt
                if (fraction >= 0.999f) {
                    canvas.drawRoundRect(rect, radius, radius, paint)
                } else {
                    canvas.save()
                    clipPath.reset()
                    clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW)
                    canvas.clipPath(clipPath)
                    canvas.drawRect(left, 0f, left + segW * fraction, safeH.toFloat(), paint)
                    canvas.restore()
                }
            }
        }

        return bitmap
    }

    fun renderSparklineBitmap(
        points: List<WidgetSparkPoint>,
        primaryColorInt: Int,
        tempColorInt: Int,
        gridColorInt: Int,
        showTempOverlay: Boolean,
        widthPx: Int,
        heightPx: Int,
    ): Bitmap {
        val (safeW, safeH) = clampSize(widthPx, heightPx)
        val bitmap = createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val padH = (safeW * 0.015f).coerceIn(3f, 10f)
        val padTop = (safeH * 0.12f).coerceIn(4f, 14f)
        val padBottom = (safeH * 0.10f).coerceIn(4f, 12f)
        val drawW = (safeW - padH * 2f).coerceAtLeast(1f)
        val drawH = (safeH - padTop - padBottom).coerceAtLeast(1f)

        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(gridColorInt, 120)
            strokeWidth = 1.5f
            style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(6f, 6f), 0f)
        }
        val midY = padTop + drawH * 0.5f
        canvas.drawLine(padH, midY, padH + drawW, midY, gridPaint)

        if (points.size < 2) {
            val baseLine = padTop + drawH * 0.72f
            canvas.drawLine(padH, baseLine, padH + drawW, baseLine, gridPaint)
            return bitmap
        }

        val minPower = points.minOf { it.powerWatts }
        val maxPower = points.maxOf { it.powerWatts }
        val powerRange = max(maxPower - minPower, 1.5f)
        val stepX = drawW / (points.size - 1).toFloat()

        val linePath = Path()
        val fillPath = Path()
        var lastX = padH
        var lastY = padTop + drawH

        points.forEachIndexed { idx, pt ->
            val x = padH + idx * stepX
            val norm = ((pt.powerWatts - minPower) / powerRange).coerceIn(0f, 1f)
            val y = padTop + drawH - norm * drawH
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, padTop + drawH)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
            lastX = x
            lastY = y
        }
        fillPath.lineTo(lastX, padTop + drawH)
        fillPath.close()

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                0f,
                padTop,
                0f,
                padTop + drawH,
                ColorUtils.setAlphaComponent(primaryColorInt, 72),
                ColorUtils.setAlphaComponent(primaryColorInt, 6),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(fillPath, fillPaint)

        if (showTempOverlay) {
            val minTemp = min(points.minOf { it.tempCelsius }, 20f)
            val maxTemp = max(points.maxOf { it.tempCelsius }, minTemp + 8f)
            val tempRange = (maxTemp - minTemp).coerceAtLeast(1f)
            val tempPath = Path()
            points.forEachIndexed { idx, pt ->
                val x = padH + idx * stepX
                val norm = ((pt.tempCelsius - minTemp) / tempRange).coerceIn(0f, 1f)
                val y = padTop + drawH - norm * drawH
                if (idx == 0) tempPath.moveTo(x, y) else tempPath.lineTo(x, y)
            }
            val tempPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ColorUtils.setAlphaComponent(tempColorInt, 195)
                strokeWidth = (safeH * 0.022f).coerceIn(2f, 4f)
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                pathEffect = DashPathEffect(floatArrayOf(8f, 6f), 0f)
            }
            canvas.drawPath(tempPath, tempPaint)
        }

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryColorInt
            strokeWidth = (safeH * 0.032f).coerceIn(2.5f, 5.5f)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(linePath, strokePaint)

        val dotRadius = (safeH * 0.045f).coerceIn(4f, 7.5f)
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryColorInt
            style = Paint.Style.FILL
        }
        canvas.drawCircle(lastX, lastY, dotRadius, dotPaint)

        return bitmap
    }

    fun renderDrainBarBitmap(
        shareFraction: Float,
        fillColorInt: Int,
        trackColorInt: Int,
        widthPx: Int,
        heightPx: Int,
    ): Bitmap {
        val (safeW, safeH) = clampSize(widthPx, heightPx)
        val bitmap = createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val radius = safeH / 2f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        paint.color = trackColorInt
        canvas.drawRoundRect(0f, 0f, safeW.toFloat(), safeH.toFloat(), radius, radius, paint)

        val fillW = (safeW * shareFraction.coerceIn(0f, 1f)).coerceAtLeast(if (shareFraction > 0f) safeH.toFloat() else 0f)
        if (fillW > 0f) {
            paint.color = fillColorInt
            canvas.drawRoundRect(0f, 0f, fillW.coerceAtMost(safeW.toFloat()), safeH.toFloat(), radius, radius, paint)
        }
        return bitmap
    }
}
