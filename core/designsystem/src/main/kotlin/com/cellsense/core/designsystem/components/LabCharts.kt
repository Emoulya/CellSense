package com.cellsense.core.designsystem.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cellsense.core.designsystem.theme.CellSenseMotion
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlin.math.abs
import kotlin.math.roundToInt

@Immutable
data class ChartPoint(
    val xFraction: Float,
    val yValue: Float,
)

@Immutable
data class ChargingBand(
    val startFraction: Float,
    val endFraction: Float,
)

@Immutable
data class DailyBarEntry(
    val shortLabel: String,
    val dayLabel: String,
    val valueText: String,
    val fraction: Float,
)

enum class ChartAxisPosition {
    LEFT,
    RIGHT,
}

enum class ChartAreaFillStyle {
    NONE,
    FLAT_12_PERCENT,
    VERTICAL_GRADIENT,
}

/**
 * High-performance Canvas line/area chart with zero-allocation point buffers, optional touch
 * scrubbing cursor, dashed cursor guideline, and live endpoint readout.
 */
@Composable
fun LabLineChart(
    points: ImmutableList<ChartPoint>,
    yMin: Float,
    yMax: Float,
    yLabels: ImmutableList<String>,
    xLabels: ImmutableList<String>,
    lineColor: Color,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 180.dp,
    yAxisPosition: ChartAxisPosition = ChartAxisPosition.LEFT,
    areaFillStyle: ChartAreaFillStyle = ChartAreaFillStyle.VERTICAL_GRADIENT,
    projectedTail: ImmutableList<ChartPoint> = persistentListOf(),
    lineWidth: Dp = 2.5.dp,
    dashedGrid: Boolean = true,
    showVerticalGrid: Boolean = true,
    showEndpointDot: Boolean = true,
    endpointBadgeText: String? = null,
    markerPointLabel: String? = null,
    smoothCurve: Boolean = true,
    selectedIndex: Int? = null,
    onPointScrubbed: ((Int?) -> Unit)? = null,
) {
    val colors = CellSenseTheme.colors
    val labelStyle = CellSenseTheme.typography.label
    val badgeStyle = CellSenseTheme.typography.labelStrong
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f) }
    val tailDashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f) }
    val linePath = remember { Path() }
    val areaPath = remember { Path() }
    val tailPath = remember { Path() }
    val mappedBuffer = remember { ArrayList<Offset>(128) }
    val tailBuffer = remember { ArrayList<Offset>(64) }

    val yMeasured = remember(yLabels, labelStyle, colors.onSurfaceMuted) {
        yLabels.map { textMeasurer.measure(it, labelStyle.copy(color = colors.onSurfaceMuted)) }
    }
    val xMeasured = remember(xLabels, labelStyle, colors.onSurfaceMuted) {
        xLabels.map { textMeasurer.measure(it, labelStyle.copy(color = colors.onSurfaceMuted)) }
    }
    val endpointBadgeMeasured = remember(endpointBadgeText, badgeStyle, colors.onSurface) {
        endpointBadgeText?.let { textMeasurer.measure(it, badgeStyle.copy(color = colors.onSurface)) }
    }
    val markerMeasured = remember(markerPointLabel, badgeStyle, lineColor) {
        markerPointLabel?.let { textMeasurer.measure(it, badgeStyle.copy(color = lineColor)) }
    }

    val maxYLabelWidthPx = remember(yMeasured) {
        yMeasured.maxOfOrNull { it.size.width }?.toFloat() ?: 0f
    }

    val latestPoints = rememberUpdatedState(points)
    val latestSelectedIndex = rememberUpdatedState(selectedIndex)
    val latestOnPointScrubbed = rememberUpdatedState(onPointScrubbed)
    val plotBoundsState = rememberUpdatedState { canvasWidth: Float, d: Density ->
        val axisPadPx = with(d) { 8.dp.toPx() }
        val edgePadPx = with(d) { 8.dp.toPx() }
        val plotLeft = resolvePlotLeft(yAxisPosition, maxYLabelWidthPx, axisPadPx, edgePadPx)
        val plotRight = resolvePlotRight(canvasWidth, yAxisPosition, maxYLabelWidthPx, axisPadPx, edgePadPx, plotLeft)
        plotLeft to plotRight
    }

    val interactionModifier = if (onPointScrubbed != null) {
        Modifier.chartScrubPointerInput(
            pointsState = latestPoints,
            selectedIndexState = latestSelectedIndex,
            plotBoundsState = plotBoundsState,
            onScrubState = latestOnPointScrubbed,
            toggleOnSameTap = true,
        )
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(chartHeight)
            .then(interactionModifier)
            .semantics { contentDescription = accessibilityLabel },
    ) {
        val axisPadPx = with(density) { 8.dp.toPx() }
        val topPad = with(density) { 12.dp.toPx() }
        val bottomPad = with(density) { 24.dp.toPx() }
        val edgePadPx = with(density) { 8.dp.toPx() }
        val plotLeft = resolvePlotLeft(yAxisPosition, maxYLabelWidthPx, axisPadPx, edgePadPx)
        val plotRight = resolvePlotRight(size.width, yAxisPosition, maxYLabelWidthPx, axisPadPx, edgePadPx, plotLeft)
        val plotTop = topPad
        val plotBottom = (size.height - bottomPad).coerceAtLeast(plotTop + 10f)
        val plotWidth = plotRight - plotLeft
        val plotHeight = plotBottom - plotTop

        val gridCount = yLabels.size.coerceAtLeast(2)
        val gridAlpha = if (dashedGrid) 0.35f else 0.45f
        val gridColor = colors.outline.copy(alpha = gridAlpha)
        val gridStrokePx = with(density) { 1.dp.toPx() }

        for (i in 0 until gridCount) {
            val fraction = i.toFloat() / (gridCount - 1)
            val y = plotTop + fraction * plotHeight
            drawLine(
                color = gridColor,
                start = Offset(plotLeft, y),
                end = Offset(plotRight, y),
                strokeWidth = gridStrokePx,
                pathEffect = if (dashedGrid) dashEffect else null,
            )
        }

        if (showVerticalGrid && xMeasured.size > 1) {
            val vCount = xMeasured.size
            val vColor = colors.outline.copy(alpha = 0.28f)
            for (i in 0 until vCount) {
                val x = plotLeft + (i.toFloat() / (vCount - 1)) * plotWidth
                drawLine(
                    color = vColor,
                    start = Offset(x, plotTop),
                    end = Offset(x, plotBottom),
                    strokeWidth = gridStrokePx,
                    pathEffect = dashEffect,
                )
            }
        }

        drawYAxisLabels(yMeasured, yAxisPosition, plotLeft, plotRight, plotTop, plotHeight, axisPadPx, size.width, size.height)
        drawXAxisLabels(xMeasured, plotLeft, plotWidth, plotBottom + with(density) { 6.dp.toPx() }, size.width)

        if (points.isEmpty()) return@Canvas

        mapPointsInPlace(points, plotLeft, plotWidth, plotBottom, plotHeight, yMin, yMax, mappedBuffer)
        buildCurvePath(linePath, mappedBuffer, smoothCurve)

        if (areaFillStyle != ChartAreaFillStyle.NONE && mappedBuffer.size >= 2) {
            areaPath.reset()
            areaPath.addPath(linePath)
            areaPath.lineTo(mappedBuffer.last().x, plotBottom)
            areaPath.lineTo(mappedBuffer.first().x, plotBottom)
            areaPath.close()

            when (areaFillStyle) {
                ChartAreaFillStyle.FLAT_12_PERCENT -> {
                    drawPath(areaPath, color = lineColor.copy(alpha = 0.12f))
                }
                ChartAreaFillStyle.VERTICAL_GRADIENT -> {
                    drawPath(
                        areaPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(lineColor.copy(alpha = 0.20f), lineColor.copy(alpha = 0.0f)),
                            startY = plotTop,
                            endY = plotBottom,
                        ),
                    )
                }
                ChartAreaFillStyle.NONE -> Unit
            }
        }

        if (projectedTail.size >= 2) {
            mapPointsInPlace(projectedTail, plotLeft, plotWidth, plotBottom, plotHeight, yMin, yMax, tailBuffer)
            buildCurvePath(tailPath, tailBuffer, smoothCurve)
            drawPath(
                path = tailPath,
                color = lineColor.copy(alpha = 0.35f),
                style = Stroke(
                    width = with(density) { 2.dp.toPx() },
                    cap = StrokeCap.Round,
                    pathEffect = tailDashEffect,
                ),
            )
        }

        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(
                width = with(density) { lineWidth.toPx() },
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )

        val validSelected = selectedIndex?.takeIf { it in mappedBuffer.indices }
        if (validSelected != null) {
            drawScrubHighlight(
                point = mappedBuffer[validSelected],
                plotTop = plotTop,
                plotBottom = plotBottom,
                cursorColor = colors.onSurfaceMuted.copy(alpha = 0.6f),
                dotColor = lineColor,
                dashEffect = dashEffect,
                strokeWidthPx = gridStrokePx,
                haloRadiusPx = with(density) { 8.dp.toPx() },
                dotRadiusPx = with(density) { 4.2.dp.toPx() },
            )
            if (endpointBadgeMeasured != null) {
                drawFloatingBadge(
                    badgeMeasured = endpointBadgeMeasured,
                    anchor = mappedBuffer[validSelected],
                    plotLeft = plotLeft,
                    plotRight = plotRight,
                    plotTop = plotTop,
                    plotBottom = plotBottom,
                    plotHeight = plotHeight,
                    surfaceColor = colors.surfaceRaised,
                    outlineColor = colors.outline,
                )
            }
        } else if (showEndpointDot && mappedBuffer.isNotEmpty()) {
            val last = mappedBuffer.last()
            drawCircle(color = lineColor, radius = with(density) { 4.2.dp.toPx() }, center = last)

            if (markerMeasured != null) {
                val mx = (last.x - markerMeasured.size.width / 2f).coerceIn(plotLeft, plotRight - markerMeasured.size.width)
                val my = (last.y - markerMeasured.size.height - with(density) { 8.dp.toPx() }).coerceAtLeast(0f)
                drawText(markerMeasured, topLeft = Offset(mx, my))
            }

            if (endpointBadgeMeasured != null) {
                drawFloatingBadge(
                    badgeMeasured = endpointBadgeMeasured,
                    anchor = last,
                    plotLeft = plotLeft,
                    plotRight = plotRight,
                    plotTop = plotTop,
                    plotBottom = plotBottom,
                    plotHeight = plotHeight,
                    surfaceColor = colors.surfaceRaised,
                    outlineColor = colors.outline,
                )
            }
        }
    }
}

/**
 * Dual-axis chart for Home Charging Profile (Fast / Taper / Trickle)
 * and Discharge Profile (Active / Mixed / Standby), with optional touch scrubbing.
 */
@Composable
fun DualAxisProfileChart(
    primaryPoints: ImmutableList<ChartPoint>,
    secondaryPoints: ImmutableList<ChartPoint>,
    primaryMin: Float,
    primaryMax: Float,
    secondaryMin: Float,
    secondaryMax: Float,
    leftAxisLabels: ImmutableList<String>,
    rightAxisLabels: ImmutableList<String>,
    stageLabels: ImmutableList<String>,
    xLabels: ImmutableList<String>,
    accentColor: Color,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 144.dp,
    selectedIndex: Int? = null,
    onPointScrubbed: ((Int?) -> Unit)? = null,
) {
    val colors = CellSenseTheme.colors
    val labelStyle = CellSenseTheme.typography.label
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }
    val primaryPath = remember { Path() }
    val secondaryPath = remember { Path() }
    val priBuffer = remember { ArrayList<Offset>(128) }
    val secBuffer = remember { ArrayList<Offset>(128) }

    val leftMeasured = remember(leftAxisLabels, labelStyle, colors.onSurfaceMuted) {
        leftAxisLabels.map { textMeasurer.measure(it, labelStyle.copy(color = colors.onSurfaceMuted)) }
    }
    val rightMeasured = remember(rightAxisLabels, labelStyle, colors.onSurfaceMuted) {
        rightAxisLabels.map { textMeasurer.measure(it, labelStyle.copy(color = colors.onSurfaceMuted)) }
    }
    val stageMeasured = remember(stageLabels, labelStyle, colors.onSurfaceMuted) {
        stageLabels.map { textMeasurer.measure(it, labelStyle.copy(color = colors.onSurfaceMuted)) }
    }
    val xMeasured = remember(xLabels, labelStyle, colors.onSurfaceMuted) {
        xLabels.map { textMeasurer.measure(it, labelStyle.copy(color = colors.onSurfaceMuted)) }
    }

    val leftWidth = remember(leftMeasured) { leftMeasured.maxOfOrNull { it.size.width }?.toFloat() ?: 0f }
    val rightWidth = remember(rightMeasured) { rightMeasured.maxOfOrNull { it.size.width }?.toFloat() ?: 0f }

    val latestPrimaryPoints = rememberUpdatedState(primaryPoints)
    val latestSelectedIndex = rememberUpdatedState(selectedIndex)
    val latestOnPointScrubbed = rememberUpdatedState(onPointScrubbed)
    val plotBoundsState = rememberUpdatedState { canvasWidth: Float, d: Density ->
        val axisPad = with(d) { 8.dp.toPx() }
        val plotLeft = leftWidth + axisPad
        val plotRight = (canvasWidth - rightWidth - axisPad).coerceAtLeast(plotLeft + 20f)
        plotLeft to plotRight
    }

    val pointerMod = if (onPointScrubbed != null) {
        Modifier.chartScrubPointerInput(
            pointsState = latestPrimaryPoints,
            selectedIndexState = latestSelectedIndex,
            plotBoundsState = plotBoundsState,
            onScrubState = latestOnPointScrubbed,
            toggleOnSameTap = true,
        )
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(chartHeight)
            .then(pointerMod)
            .semantics { contentDescription = accessibilityLabel },
    ) {
        val axisPad = with(density) { 8.dp.toPx() }
        val topPad = with(density) { 20.dp.toPx() }
        val bottomPad = with(density) { 24.dp.toPx() }
        val plotLeft = leftWidth + axisPad
        val plotRight = (size.width - rightWidth - axisPad).coerceAtLeast(plotLeft + 20f)
        val plotTop = topPad
        val plotBottom = (size.height - bottomPad).coerceAtLeast(plotTop + 10f)
        val plotWidth = plotRight - plotLeft
        val plotHeight = plotBottom - plotTop

        val gridColor = colors.outline.copy(alpha = 0.45f)
        val stroke1dp = with(density) { 1.dp.toPx() }
        for (i in 0..3) {
            val y = plotTop + (i / 3f) * plotHeight
            drawLine(gridColor, Offset(plotLeft, y), Offset(plotRight, y), strokeWidth = stroke1dp)
        }

        if (stageMeasured.isNotEmpty()) {
            val stagePositions = listOf(0.18f, 0.56f, 0.88f)
            stageMeasured.forEachIndexed { i, layout ->
                val frac = stagePositions.getOrElse(i) { (i + 0.5f) / stageMeasured.size }
                val x = (plotLeft + frac * plotWidth - layout.size.width / 2f).coerceIn(plotLeft, plotRight - layout.size.width)
                drawText(layout, topLeft = Offset(x, 0f))
            }
        }

        if (leftMeasured.size >= 2) {
            val topL = leftMeasured.first()
            val botL = leftMeasured.last()
            drawText(topL, topLeft = Offset((plotLeft - axisPad - topL.size.width).coerceAtLeast(0f), plotTop - topL.size.height / 2f))
            drawText(botL, topLeft = Offset((plotLeft - axisPad - botL.size.width).coerceAtLeast(0f), plotBottom - botL.size.height / 2f))
        }
        if (rightMeasured.size >= 2) {
            val topR = rightMeasured.first()
            val botR = rightMeasured.last()
            drawText(topR, topLeft = Offset(plotRight + axisPad, plotTop - topR.size.height / 2f))
            drawText(botR, topLeft = Offset(plotRight + axisPad, plotBottom - botR.size.height / 2f))
        }

        drawXAxisLabels(xMeasured, plotLeft, plotWidth, plotBottom + with(density) { 6.dp.toPx() }, size.width)

        val stroke2dp = with(density) { 2.dp.toPx() }
        if (secondaryPoints.size >= 2) {
            mapPointsInPlace(secondaryPoints, plotLeft, plotWidth, plotBottom, plotHeight, secondaryMin, secondaryMax, secBuffer)
            buildCurvePath(secondaryPath, secBuffer, smooth = true)
            drawPath(
                path = secondaryPath,
                color = colors.onSurfaceMuted.copy(alpha = 0.72f),
                style = Stroke(width = stroke2dp, cap = StrokeCap.Round),
            )
        }

        if (primaryPoints.size >= 2) {
            mapPointsInPlace(primaryPoints, plotLeft, plotWidth, plotBottom, plotHeight, primaryMin, primaryMax, priBuffer)
            buildCurvePath(primaryPath, priBuffer, smooth = true)
            drawPath(
                path = primaryPath,
                color = accentColor,
                style = Stroke(width = stroke2dp, cap = StrokeCap.Round),
            )

            val validSelected = selectedIndex?.takeIf { it in priBuffer.indices }
            if (validSelected != null) {
                drawScrubHighlight(
                    point = priBuffer[validSelected],
                    plotTop = plotTop,
                    plotBottom = plotBottom,
                    cursorColor = colors.onSurfaceMuted.copy(alpha = 0.6f),
                    dotColor = accentColor,
                    dashEffect = dashEffect,
                    strokeWidthPx = stroke1dp,
                    haloRadiusPx = with(density) { 7.dp.toPx() },
                    dotRadiusPx = with(density) { 4.dp.toPx() },
                )
            }
        }
    }
}

/**
 * Interactive History chart with subtle charging interval bands, area fill,
 * dashed cursor line, and touch scrubbing.
 */
@Composable
fun HistoryBandChart(
    points: ImmutableList<ChartPoint>,
    chargingBands: ImmutableList<ChargingBand>,
    yMin: Float,
    yMax: Float,
    yLabels: ImmutableList<String>,
    xLabels: ImmutableList<String>,
    selectedIndex: Int?,
    onPointSelected: (Int) -> Unit,
    lineColor: Color,
    chargingBandColor: Color,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 176.dp,
) {
    val colors = CellSenseTheme.colors
    val labelStyle = CellSenseTheme.typography.label
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val linePath = remember { Path() }
    val areaPath = remember { Path() }
    val tailLinePath = remember { Path() }
    val tailAreaPath = remember { Path() }
    val mappedBuffer = remember { ArrayList<Offset>(256) }
    val cursorDash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }

    val yMeasured = remember(yLabels, labelStyle, colors.onSurfaceMuted) {
        yLabels.map { textMeasurer.measure(it, labelStyle.copy(color = colors.onSurfaceMuted)) }
    }
    val xMeasured = remember(xLabels, labelStyle, colors.onSurfaceMuted) {
        xLabels.map { textMeasurer.measure(it, labelStyle.copy(color = colors.onSurfaceMuted)) }
    }
    val maxYWidth = remember(yMeasured) { yMeasured.maxOfOrNull { it.size.width }?.toFloat() ?: 0f }

    val latestPoints = rememberUpdatedState(points)
    val latestSelectedIndex = rememberUpdatedState(selectedIndex)
    val latestOnPointSelected = rememberUpdatedState<((Int?) -> Unit)?> { idx ->
        if (idx != null) onPointSelected(idx)
    }
    val plotBoundsState = rememberUpdatedState { canvasWidth: Float, d: Density ->
        val axisPad = with(d) { 8.dp.toPx() }
        val plotLeft = maxYWidth + axisPad
        val plotRight = (canvasWidth - with(d) { 4.dp.toPx() }).coerceAtLeast(plotLeft + 20f)
        plotLeft to plotRight
    }
    val pointerMod = Modifier.chartScrubPointerInput(
        pointsState = latestPoints,
        selectedIndexState = latestSelectedIndex,
        plotBoundsState = plotBoundsState,
        onScrubState = latestOnPointSelected,
        toggleOnSameTap = false,
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(chartHeight)
            .then(pointerMod)
            .semantics { contentDescription = accessibilityLabel },
    ) {
        val axisPad = with(density) { 8.dp.toPx() }
        val plotLeft = maxYWidth + axisPad
        val plotRight = (size.width - with(density) { 4.dp.toPx() }).coerceAtLeast(plotLeft + 20f)
        val plotTop = with(density) { 12.dp.toPx() }
        val plotBottom = (size.height - with(density) { 24.dp.toPx() }).coerceAtLeast(plotTop + 10f)
        val plotWidth = plotRight - plotLeft
        val plotHeight = plotBottom - plotTop

        chargingBands.forEach { band ->
            val bx = plotLeft + band.startFraction.coerceIn(0f, 1f) * plotWidth
            val bw = ((band.endFraction - band.startFraction).coerceAtLeast(0.01f) * plotWidth)
                .coerceAtMost(plotRight - bx)
            if (bw > 0f) {
                drawRect(
                    color = chargingBandColor.copy(alpha = 0.12f),
                    topLeft = Offset(bx, plotTop),
                    size = Size(bw, plotHeight),
                )
            }
        }

        val gridColor = colors.outline.copy(alpha = 0.4f)
        val stroke1dp = with(density) { 1.dp.toPx() }
        for (i in 0..4) {
            val y = plotTop + (i / 4f) * plotHeight
            drawLine(gridColor, Offset(plotLeft, y), Offset(plotRight, y), strokeWidth = stroke1dp)
        }

        drawYAxisLabels(yMeasured, ChartAxisPosition.LEFT, plotLeft, plotRight, plotTop, plotHeight, axisPad, size.width, size.height)
        drawXAxisLabels(xMeasured, plotLeft, plotWidth, plotBottom + with(density) { 6.dp.toPx() }, size.width)

        if (points.isEmpty()) return@Canvas

        mapPointsInPlace(points, plotLeft, plotWidth, plotBottom, plotHeight, yMin, yMax, mappedBuffer)

        val idx = (selectedIndex ?: mappedBuffer.lastIndex).coerceIn(0, mappedBuffer.lastIndex)
        val activeMapped = mappedBuffer.subList(0, idx + 1)
        val tailMapped = mappedBuffer.subList(idx, mappedBuffer.size)

        if (activeMapped.size >= 2) {
            buildCurvePath(linePath, activeMapped, smooth = false)
            areaPath.reset()
            areaPath.addPath(linePath)
            areaPath.lineTo(activeMapped.last().x, plotBottom)
            areaPath.lineTo(activeMapped.first().x, plotBottom)
            areaPath.close()
            drawPath(
                path = areaPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = 0.20f), lineColor.copy(alpha = 0.02f)),
                    startY = plotTop,
                    endY = plotBottom,
                ),
            )
            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(width = with(density) { 2.2.dp.toPx() }, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        if (tailMapped.size >= 2) {
            buildCurvePath(tailLinePath, tailMapped, smooth = false)
            tailAreaPath.reset()
            tailAreaPath.addPath(tailLinePath)
            tailAreaPath.lineTo(tailMapped.last().x, plotBottom)
            tailAreaPath.lineTo(tailMapped.first().x, plotBottom)
            tailAreaPath.close()
            drawPath(tailAreaPath, color = lineColor.copy(alpha = 0.05f))
            drawPath(
                path = tailLinePath,
                color = lineColor.copy(alpha = 0.30f),
                style = Stroke(width = with(density) { 2.dp.toPx() }, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        drawScrubHighlight(
            point = mappedBuffer[idx],
            plotTop = plotTop,
            plotBottom = plotBottom,
            cursorColor = colors.onSurfaceMuted.copy(alpha = 0.6f),
            dotColor = lineColor,
            dashEffect = cursorDash,
            strokeWidthPx = stroke1dp,
            haloRadiusPx = with(density) { 8.dp.toPx() },
            dotRadiusPx = with(density) { 4.2.dp.toPx() },
        )
    }
}

/**
 * Stepped area chart for 0.1°C resolution battery temperature telemetry,
 * upgraded with full Y/X axes, subtle gridlines, and touch scrubbing.
 */
@Composable
fun SteppedAreaChart(
    points: ImmutableList<ChartPoint>,
    yMin: Float,
    yMax: Float,
    yMaxLabel: String,
    yMinLabel: String,
    lineColor: Color,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    chartHeight: Dp = 180.dp,
    yMidLabel: String? = null,
    xLabels: ImmutableList<String> = persistentListOf(),
    selectedIndex: Int? = null,
    onPointScrubbed: ((Int?) -> Unit)? = null,
) {
    val colors = CellSenseTheme.colors
    val labelStyle = CellSenseTheme.typography.label
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f) }
    val linePath = remember { Path() }
    val areaPath = remember { Path() }
    val mappedBuffer = remember { ArrayList<Offset>(128) }

    val yLabels = remember(yMaxLabel, yMidLabel, yMinLabel) {
        if (!yMidLabel.isNullOrBlank()) listOf(yMaxLabel, yMidLabel, yMinLabel) else listOf(yMaxLabel, yMinLabel)
    }
    val yMeasured = remember(yLabels, labelStyle, colors.onSurfaceMuted) {
        yLabels.map { textMeasurer.measure(it, labelStyle.copy(color = colors.onSurfaceMuted)) }
    }
    val xMeasured = remember(xLabels, labelStyle, colors.onSurfaceMuted) {
        xLabels.map { textMeasurer.measure(it, labelStyle.copy(color = colors.onSurfaceMuted)) }
    }
    val maxYWidth = remember(yMeasured) { yMeasured.maxOfOrNull { it.size.width }?.toFloat() ?: 0f }

    val latestPoints = rememberUpdatedState(points)
    val latestSelectedIndex = rememberUpdatedState(selectedIndex)
    val latestOnPointScrubbed = rememberUpdatedState(onPointScrubbed)
    val plotBoundsState = rememberUpdatedState { canvasWidth: Float, d: Density ->
        val axisPad = with(d) { 8.dp.toPx() }
        val edgePad = with(d) { 8.dp.toPx() }
        val plotLeft = resolvePlotLeft(ChartAxisPosition.LEFT, maxYWidth, axisPad, edgePad)
        val plotRight = (canvasWidth - edgePad).coerceAtLeast(plotLeft + 20f)
        plotLeft to plotRight
    }

    val pointerMod = if (onPointScrubbed != null) {
        Modifier.chartScrubPointerInput(
            pointsState = latestPoints,
            selectedIndexState = latestSelectedIndex,
            plotBoundsState = plotBoundsState,
            onScrubState = latestOnPointScrubbed,
            toggleOnSameTap = true,
        )
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(chartHeight)
            .then(pointerMod)
            .semantics { contentDescription = accessibilityLabel },
    ) {
        val axisPad = with(density) { 8.dp.toPx() }
        val edgePad = with(density) { 8.dp.toPx() }
        val plotLeft = resolvePlotLeft(ChartAxisPosition.LEFT, maxYWidth, axisPad, edgePad)
        val plotRight = (size.width - edgePad).coerceAtLeast(plotLeft + 20f)
        val plotTop = with(density) { 10.dp.toPx() }
        val bottomPad = if (xMeasured.isNotEmpty()) with(density) { 24.dp.toPx() } else with(density) { 10.dp.toPx() }
        val plotBottom = (size.height - bottomPad).coerceAtLeast(plotTop + 10f)
        val plotWidth = plotRight - plotLeft
        val plotHeight = plotBottom - plotTop

        val gridColor = colors.outline.copy(alpha = 0.35f)
        val gridStroke = with(density) { 1.dp.toPx() }
        val gridCount = yMeasured.size.coerceAtLeast(2)
        for (i in 0 until gridCount) {
            val y = plotTop + (i.toFloat() / (gridCount - 1)) * plotHeight
            drawLine(gridColor, Offset(plotLeft, y), Offset(plotRight, y), strokeWidth = gridStroke, pathEffect = dashEffect)
        }

        drawYAxisLabels(yMeasured, ChartAxisPosition.LEFT, plotLeft, plotRight, plotTop, plotHeight, axisPad, size.width, size.height)
        drawXAxisLabels(xMeasured, plotLeft, plotWidth, plotBottom + with(density) { 6.dp.toPx() }, size.width)

        if (points.isEmpty()) return@Canvas
        mapPointsInPlace(points, plotLeft, plotWidth, plotBottom, plotHeight, yMin, yMax, mappedBuffer)

        linePath.reset()
        linePath.moveTo(mappedBuffer.first().x, mappedBuffer.first().y)
        for (i in 1 until mappedBuffer.size) {
            val prev = mappedBuffer[i - 1]
            val curr = mappedBuffer[i]
            linePath.lineTo(curr.x, prev.y)
            linePath.lineTo(curr.x, curr.y)
        }

        areaPath.reset()
        areaPath.addPath(linePath)
        areaPath.lineTo(mappedBuffer.last().x, plotBottom)
        areaPath.lineTo(mappedBuffer.first().x, plotBottom)
        areaPath.close()

        drawPath(
            path = areaPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.20f), lineColor.copy(alpha = 0.0f)),
                startY = plotTop,
                endY = plotBottom,
            ),
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = with(density) { 2.4.dp.toPx() }, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        val validSelected = selectedIndex?.takeIf { it in mappedBuffer.indices }
        if (validSelected != null) {
            drawScrubHighlight(
                point = mappedBuffer[validSelected],
                plotTop = plotTop,
                plotBottom = plotBottom,
                cursorColor = colors.onSurfaceMuted.copy(alpha = 0.6f),
                dotColor = lineColor,
                dashEffect = dashEffect,
                strokeWidthPx = gridStroke,
                haloRadiusPx = with(density) { 7.dp.toPx() },
                dotRadiusPx = with(density) { 4.dp.toPx() },
            )
        } else {
            drawCircle(color = lineColor, radius = with(density) { 4.dp.toPx() }, center = mappedBuffer.last())
        }
    }
}

/**
 * 7-day screen-on bar chart with optional Y-axis scale references and full 48dp touch columns
 * unifying bar + day label into a single accessible hit target.
 */
@Composable
fun DailyBarChart(
    entries: ImmutableList<DailyBarEntry>,
    selectedIndex: Int,
    onBarSelected: (Int) -> Unit,
    barColor: Color,
    modifier: Modifier = Modifier,
    yAxisLabels: ImmutableList<String> = persistentListOf(),
    minBarFraction: Float = 0.04f,
) {
    val colors = CellSenseTheme.colors
    val reducedMotion = CellSenseTheme.isReducedMotion
    val barAreaHeight = 120.dp

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        if (yAxisLabels.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .height(barAreaHeight)
                    .padding(end = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End,
            ) {
                yAxisLabels.forEach { label ->
                    Text(
                        text = label,
                        style = CellSenseTheme.typography.label,
                        color = colors.onSurfaceMuted,
                        maxLines = 1,
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barAreaHeight),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                repeat(3) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.outline.copy(alpha = 0.45f)),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                entries.forEachIndexed { index, entry ->
                    val isSelected = index == selectedIndex
                    val targetFraction = entry.fraction.coerceIn(minBarFraction, 1f)
                    val animatedFraction by animateFloatAsState(
                        targetValue = targetFraction,
                        animationSpec = tween(
                            durationMillis = if (reducedMotion) 0 else CellSenseMotion.CHART_DRAW_MS,
                            easing = CellSenseMotion.EaseOut,
                        ),
                        label = "DailyBarHeight_$index",
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = CellSenseTheme.spacing.touchTarget)
                            .clip(CellSenseTheme.shapes.control)
                            .clickable(
                                role = Role.Button,
                                onClick = { onBarSelected(index) },
                            )
                            .semantics {
                                selected = isSelected
                                contentDescription = "${entry.dayLabel}: ${entry.valueText}"
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(barAreaHeight),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            val resolvedBarColor = when {
                                isSelected -> barColor
                                entry.fraction <= 0f && minBarFraction < 0.04f -> barColor.copy(alpha = 0.14f)
                                else -> barColor.copy(alpha = 0.30f)
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.76f)
                                    .fillMaxHeight(animatedFraction)
                                    .clip(CellSenseTheme.shapes.barTop)
                                    .background(resolvedBarColor),
                            )
                        }
                        Text(
                            text = entry.shortLabel,
                            style = if (isSelected) CellSenseTheme.typography.labelStrong else CellSenseTheme.typography.label,
                            color = if (isSelected) colors.onSurface else colors.onSurfaceMuted,
                            modifier = Modifier.padding(top = 8.dp),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Calibrated 4-zone segmented thermal meter replacing rainbow gradients:
 * Cold (<15°C) | Optimal Safe (15–35°C) | Warm (35–42°C) | Overheat (>42°C).
 */
@Composable
fun ThermalZoneScaleBar(
    tempCelsius: Float,
    tickLabels: ImmutableList<String>,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    val labelStyle = CellSenseTheme.typography.label
    val strongLabelStyle = CellSenseTheme.typography.labelStrong
    val textMeasurer = rememberTextMeasurer()
    val markerFraction = (tempCelsius / 50f).coerceIn(0.02f, 0.98f)
    val zoneColors = listOf(
        colors.discharge,
        colors.positive,
        colors.charge,
        colors.negative,
    )
    // Threshold boundaries on 0–50°C scale: 15°C (0.30), 35°C (0.70), 42°C (0.84)
    val zoneBounds = listOf(0.0f to 0.30f, 0.30f to 0.70f, 0.70f to 0.84f, 0.84f to 1.0f)
    val tickPositions = listOf(0.0f, 0.30f, 0.70f, 1.0f)
    val activeZoneIndex = when {
        tempCelsius < 15f -> 0
        tempCelsius <= 35f -> 1
        tempCelsius <= 42f -> 2
        else -> 3
    }

    val tickMeasured = remember(tickLabels, colors.positive, colors.onSurfaceMuted, labelStyle, strongLabelStyle) {
        tickLabels.mapIndexed { idx, label ->
            val isMiddleSafe = tickLabels.size == 4 && (idx == 1 || idx == 2)
            textMeasurer.measure(
                text = label,
                style = (if (isMiddleSafe) strongLabelStyle else labelStyle).copy(
                    color = if (isMiddleSafe) colors.positive else colors.onSurfaceMuted,
                ),
            )
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .semantics { contentDescription = accessibilityLabel },
    ) {
        val barHeight = 8.dp.toPx()
        val barTop = 3.dp.toPx()
        val gapPx = 3.dp.toPx()
        val cornerPx = 4.dp.toPx()

        zoneBounds.forEachIndexed { index, (startFrac, endFrac) ->
            val startX = startFrac * size.width + if (index > 0) gapPx / 2f else 0f
            val endX = endFrac * size.width - if (index < zoneBounds.lastIndex) gapPx / 2f else 0f
            val width = (endX - startX).coerceAtLeast(2f)
            val isCurrentZone = index == activeZoneIndex
            drawRoundRect(
                color = zoneColors[index].copy(alpha = if (isCurrentZone) 0.90f else 0.22f),
                topLeft = Offset(startX, barTop),
                size = Size(width, barHeight),
                cornerRadius = CornerRadius(cornerPx, cornerPx),
            )
        }

        val markerX = (markerFraction * size.width)
            .coerceIn(4.dp.toPx(), (size.width - 4.dp.toPx()).coerceAtLeast(4f))
        val casingW = 6.dp.toPx()
        drawRoundRect(
            color = colors.background,
            topLeft = Offset(markerX - casingW / 2f, 0f),
            size = Size(casingW, 14.dp.toPx()),
            cornerRadius = CornerRadius(casingW / 2f, casingW / 2f),
        )
        val needleW = 2.5.dp.toPx()
        drawRoundRect(
            color = colors.onSurface,
            topLeft = Offset(markerX - needleW / 2f, 1.dp.toPx()),
            size = Size(needleW, 12.dp.toPx()),
            cornerRadius = CornerRadius(needleW / 2f, needleW / 2f),
        )

        val tickY = 18.dp.toPx()
        tickMeasured.forEachIndexed { idx, layout ->
            val frac = tickPositions.getOrElse(idx) { idx.toFloat() / (tickMeasured.size - 1).coerceAtLeast(1) }
            val rawX = when (idx) {
                0 -> 0f
                tickMeasured.lastIndex -> size.width - layout.size.width
                else -> (frac * size.width - layout.size.width / 2f)
                    .coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
            }
            drawText(layout, topLeft = Offset(rawX, tickY))
        }
    }
}

private fun Modifier.chartScrubPointerInput(
    pointsState: State<ImmutableList<ChartPoint>>,
    selectedIndexState: State<Int?>,
    plotBoundsState: State<(canvasWidth: Float, density: Density) -> Pair<Float, Float>>,
    onScrubState: State<((Int?) -> Unit)?>,
    toggleOnSameTap: Boolean = true,
): Modifier = this
    .systemGestureExclusion()
    .pointerInput(Unit) {
        val touchSlop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (onScrubState.value == null || pointsState.value.isEmpty()) return@awaitEachGesture

            fun indexAtX(x: Float): Int? {
                val pts = pointsState.value
                if (pts.isEmpty()) return null
                val (plotLeft, plotRight) = plotBoundsState.value(size.width.toFloat(), this@pointerInput)
                val plotSpan = (plotRight - plotLeft).coerceAtLeast(1f)
                val fraction = ((x - plotLeft) / plotSpan).coerceIn(0f, 1f)
                return findNearestPointIndex(pts, fraction)
            }

            val pointerId = down.id
            var isDraggingHorizontally = false
            var isCancelled = false
            var lastNotifiedIndex: Int? = null

            // Fase 1: Bedakan tap, scrub horizontal, atau scroll vertikal halaman
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == pointerId }
                if (change == null || change.isConsumed) {
                    isCancelled = true
                    break
                }
                if (!change.pressed) {
                    change.consume()
                    break
                }
                val dx = change.position.x - down.position.x
                val dy = change.position.y - down.position.y
                if (abs(dx) > touchSlop && abs(dx) >= abs(dy)) {
                    isDraggingHorizontally = true
                    change.consume()
                    indexAtX(change.position.x)?.let { idx ->
                        lastNotifiedIndex = idx
                        onScrubState.value?.invoke(idx)
                    }
                    break
                } else if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                    // Biarkan verticalScroll induk yang mengambil alih
                    isCancelled = true
                    break
                }
            }

            if (isDraggingHorizontally) {
                // Fase 2: Kunci scrub horizontal mulus sampai jari diangkat
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                    if (!change.pressed) {
                        change.consume()
                        break
                    }
                    change.consume()
                    indexAtX(change.position.x)?.let { idx ->
                        if (idx != lastNotifiedIndex) {
                            lastNotifiedIndex = idx
                            onScrubState.value?.invoke(idx)
                        }
                    }
                }
            } else if (!isCancelled) {
                indexAtX(down.position.x)?.let { nearest ->
                    val currentSelected = selectedIndexState.value
                    val next = if (toggleOnSameTap && currentSelected == nearest) null else nearest
                    onScrubState.value?.invoke(next)
                }
            }
        }
    }

private fun resolvePlotLeft(
    yAxisPosition: ChartAxisPosition,
    maxYLabelWidthPx: Float,
    axisPadPx: Float,
    edgePadPx: Float,
): Float = if (yAxisPosition == ChartAxisPosition.LEFT && maxYLabelWidthPx > 0f) {
    maxYLabelWidthPx + axisPadPx
} else {
    edgePadPx
}

private fun resolvePlotRight(
    canvasWidth: Float,
    yAxisPosition: ChartAxisPosition,
    maxYLabelWidthPx: Float,
    axisPadPx: Float,
    edgePadPx: Float,
    plotLeft: Float,
): Float = (
    if (yAxisPosition == ChartAxisPosition.RIGHT && maxYLabelWidthPx > 0f) {
        canvasWidth - maxYLabelWidthPx - axisPadPx
    } else {
        canvasWidth - edgePadPx
    }
    ).coerceAtLeast(plotLeft + 10f)

private fun mapPointsInPlace(
    points: List<ChartPoint>,
    plotLeft: Float,
    plotWidth: Float,
    plotBottom: Float,
    plotHeight: Float,
    yMin: Float,
    yMax: Float,
    outBuffer: MutableList<Offset>,
) {
    outBuffer.clear()
    val rangeSpan = (yMax - yMin).takeIf { it > 0.0001f } ?: 1f
    for (i in points.indices) {
        val p = points[i]
        val x = plotLeft + p.xFraction.coerceIn(0f, 1f) * plotWidth
        val normY = ((p.yValue - yMin) / rangeSpan).coerceIn(0f, 1f)
        val y = plotBottom - normY * plotHeight
        outBuffer.add(Offset(x, y))
    }
}

private fun DrawScope.drawYAxisLabels(
    yMeasured: List<TextLayoutResult>,
    yAxisPosition: ChartAxisPosition,
    plotLeft: Float,
    plotRight: Float,
    plotTop: Float,
    plotHeight: Float,
    axisPadPx: Float,
    canvasWidth: Float,
    canvasHeight: Float,
) {
    yMeasured.forEachIndexed { index, layout ->
        val fraction = index.toFloat() / (yMeasured.size - 1).coerceAtLeast(1)
        val yCenter = plotTop + fraction * plotHeight
        val yText = (yCenter - layout.size.height / 2f).coerceIn(0f, canvasHeight - layout.size.height)
        val xText = if (yAxisPosition == ChartAxisPosition.LEFT) {
            (plotLeft - axisPadPx - layout.size.width).coerceAtLeast(0f)
        } else {
            (canvasWidth - layout.size.width).coerceAtLeast(plotRight + 4f)
        }
        drawText(layout, topLeft = Offset(xText, yText))
    }
}

private fun DrawScope.drawXAxisLabels(
    xMeasured: List<TextLayoutResult>,
    plotLeft: Float,
    plotWidth: Float,
    xLabelY: Float,
    canvasWidth: Float,
) {
    if (xMeasured.isEmpty()) return
    xMeasured.forEachIndexed { index, layout ->
        val frac = if (xMeasured.size == 1) 0f else index.toFloat() / (xMeasured.size - 1)
        val rawX = plotLeft + frac * plotWidth
        val xPos = when {
            xMeasured.size <= 3 && index == 0 -> rawX
            xMeasured.size <= 3 && index == xMeasured.lastIndex -> (rawX - layout.size.width).coerceAtLeast(plotLeft)
            else -> (rawX - layout.size.width / 2f).coerceIn(0f, canvasWidth - layout.size.width)
        }
        drawText(layout, topLeft = Offset(xPos, xLabelY))
    }
}

private fun DrawScope.drawScrubHighlight(
    point: Offset,
    plotTop: Float,
    plotBottom: Float,
    cursorColor: Color,
    dotColor: Color,
    dashEffect: PathEffect,
    strokeWidthPx: Float,
    haloRadiusPx: Float,
    dotRadiusPx: Float,
) {
    drawLine(
        color = cursorColor,
        start = Offset(point.x, plotTop),
        end = Offset(point.x, plotBottom),
        strokeWidth = strokeWidthPx,
        pathEffect = dashEffect,
    )
    drawCircle(color = dotColor.copy(alpha = 0.22f), radius = haloRadiusPx, center = point)
    drawCircle(color = dotColor, radius = dotRadiusPx, center = point)
}

private fun DrawScope.drawFloatingBadge(
    badgeMeasured: TextLayoutResult,
    anchor: Offset,
    plotLeft: Float,
    plotRight: Float,
    plotTop: Float,
    plotBottom: Float,
    plotHeight: Float,
    surfaceColor: Color,
    outlineColor: Color,
) {
    val padH = 8.dp.toPx()
    val padV = 4.dp.toPx()
    val badgeW = badgeMeasured.size.width + padH * 2
    val badgeH = badgeMeasured.size.height + padV * 2
    val badgeX = (anchor.x - badgeW - 6.dp.toPx()).coerceIn(plotLeft, plotRight - badgeW)
    val placeAbove = anchor.y > (plotTop + plotHeight * 0.65f)
    val badgeY = if (placeAbove) {
        (anchor.y - badgeH - 10.dp.toPx()).coerceAtLeast(plotTop)
    } else {
        (anchor.y + 10.dp.toPx()).coerceAtMost(plotBottom - badgeH)
    }
    val corner = 6.dp.toPx()
    drawRoundRect(
        color = surfaceColor,
        topLeft = Offset(badgeX, badgeY),
        size = Size(badgeW, badgeH),
        cornerRadius = CornerRadius(corner, corner),
    )
    drawRoundRect(
        color = outlineColor,
        topLeft = Offset(badgeX, badgeY),
        size = Size(badgeW, badgeH),
        cornerRadius = CornerRadius(corner, corner),
        style = Stroke(width = 1.dp.toPx()),
    )
    drawText(badgeMeasured, topLeft = Offset(badgeX + padH, badgeY + padV))
}

private fun buildCurvePath(
    path: Path,
    points: List<Offset>,
    smooth: Boolean,
) {
    path.reset()
    if (points.isEmpty()) return
    path.moveTo(points.first().x, points.first().y)
    if (points.size == 1) return

    if (!smooth || points.size < 3) {
        for (i in 1 until points.size) {
            path.lineTo(points[i].x, points[i].y)
        }
        return
    }

    for (i in 1 until points.size) {
        val prev = points[i - 1]
        val curr = points[i]
        val midX = (prev.x + curr.x) / 2f
        path.cubicTo(
            midX, prev.y,
            midX, curr.y,
            curr.x, curr.y,
        )
    }
}

private fun findNearestPointIndex(points: List<ChartPoint>, targetFraction: Float): Int {
    if (points.isEmpty()) return 0
    var bestIdx = 0
    var bestDist = Float.MAX_VALUE
    points.forEachIndexed { index, point ->
        val dist = abs(point.xFraction - targetFraction)
        if (dist < bestDist) {
            bestDist = dist
            bestIdx = index
        }
    }
    return bestIdx
}

@Preview(showBackground = true, backgroundColor = 0xFF0B0E14)
@Composable
private fun LabLineChartPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
        LabLineChart(
            points = persistentListOf(
                ChartPoint(0.0f, 4.10f),
                ChartPoint(0.35f, 4.10f),
                ChartPoint(0.65f, 4.02f),
                ChartPoint(1.0f, 4.02f),
            ),
            yMin = 3.9f,
            yMax = 4.15f,
            yLabels = persistentListOf("4.1V", "4.0V", "3.9V"),
            xLabels = persistentListOf("9m", "6m", "3m", "0m"),
            lineColor = CellSenseTheme.colors.charge,
            yAxisPosition = ChartAxisPosition.LEFT,
            areaFillStyle = ChartAreaFillStyle.NONE,
            endpointBadgeText = "4.02 V",
            accessibilityLabel = "Voltage preview chart",
        )
    }
}
