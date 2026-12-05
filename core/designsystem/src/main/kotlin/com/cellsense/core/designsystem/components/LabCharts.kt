package com.cellsense.core.designsystem.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
 * High-performance Canvas line/area chart matching Stitch laboratory plots.
 * Pre-measures text layouts and reuses Path instances to avoid allocations during draw.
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

    val interactionModifier = if (onPointScrubbed != null && points.isNotEmpty()) {
        Modifier
            .pointerInput(points, yAxisPosition, maxYLabelWidthPx) {
                val axisPadPx = 8.dp.toPx()
                val edgePadPx = 8.dp.toPx()
                val plotLeft = if (yAxisPosition == ChartAxisPosition.LEFT && maxYLabelWidthPx > 0f) {
                    maxYLabelWidthPx + axisPadPx
                } else {
                    edgePadPx
                }
                val plotRight = (
                    if (yAxisPosition == ChartAxisPosition.RIGHT && maxYLabelWidthPx > 0f) {
                        size.width - maxYLabelWidthPx - axisPadPx
                    } else {
                        size.width - edgePadPx
                    }
                    ).coerceAtLeast(plotLeft + 10f)
                val plotSpan = (plotRight - plotLeft).coerceAtLeast(1f)
                detectTapGestures { offset ->
                    val fraction = ((offset.x - plotLeft) / plotSpan).coerceIn(0f, 1f)
                    onPointScrubbed(findNearestPointIndex(points, fraction))
                }
            }
            .pointerInput(points, yAxisPosition, maxYLabelWidthPx) {
                val axisPadPx = 8.dp.toPx()
                val edgePadPx = 8.dp.toPx()
                val plotLeft = if (yAxisPosition == ChartAxisPosition.LEFT && maxYLabelWidthPx > 0f) {
                    maxYLabelWidthPx + axisPadPx
                } else {
                    edgePadPx
                }
                val plotRight = (
                    if (yAxisPosition == ChartAxisPosition.RIGHT && maxYLabelWidthPx > 0f) {
                        size.width - maxYLabelWidthPx - axisPadPx
                    } else {
                        size.width - edgePadPx
                    }
                    ).coerceAtLeast(plotLeft + 10f)
                val plotSpan = (plotRight - plotLeft).coerceAtLeast(1f)
                detectHorizontalDragGestures(
                    onDragEnd = { onPointScrubbed(null) },
                    onDragCancel = { onPointScrubbed(null) },
                ) { change, _ ->
                    val fraction = ((change.position.x - plotLeft) / plotSpan).coerceIn(0f, 1f)
                    onPointScrubbed(findNearestPointIndex(points, fraction))
                }
            }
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
        val leftPad = if (yAxisPosition == ChartAxisPosition.LEFT && maxYLabelWidthPx > 0f) {
            maxYLabelWidthPx + axisPadPx
        } else {
            with(density) { 8.dp.toPx() }
        }
        val rightPad = if (yAxisPosition == ChartAxisPosition.RIGHT && maxYLabelWidthPx > 0f) {
            size.width - maxYLabelWidthPx - axisPadPx
        } else {
            size.width - with(density) { 8.dp.toPx() }
        }

        val plotLeft = leftPad
        val plotRight = rightPad.coerceAtLeast(plotLeft + 10f)
        val plotTop = topPad
        val plotBottom = (size.height - bottomPad).coerceAtLeast(plotTop + 10f)
        val plotWidth = plotRight - plotLeft
        val plotHeight = plotBottom - plotTop

        val gridCount = yLabels.size.coerceAtLeast(2)
        val gridAlpha = if (dashedGrid) 0.25f else 0.40f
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
            val vColor = colors.outline.copy(alpha = 0.22f)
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

        // Draw Y-axis labels
        yMeasured.forEachIndexed { index, layout ->
            val fraction = index.toFloat() / (yMeasured.size - 1).coerceAtLeast(1)
            val yCenter = plotTop + fraction * plotHeight
            val yText = (yCenter - layout.size.height / 2f).coerceIn(0f, size.height - layout.size.height)
            val xText = if (yAxisPosition == ChartAxisPosition.LEFT) {
                (plotLeft - axisPadPx - layout.size.width).coerceAtLeast(0f)
            } else {
                (size.width - layout.size.width).coerceAtLeast(plotRight + 4f)
            }
            drawText(layout, topLeft = Offset(xText, yText))
        }

        // Draw X-axis labels
        if (xMeasured.isNotEmpty()) {
            val xLabelY = plotBottom + with(density) { 6.dp.toPx() }
            xMeasured.forEachIndexed { index, layout ->
                val frac = if (xMeasured.size == 1) 0f else index.toFloat() / (xMeasured.size - 1)
                val rawX = plotLeft + frac * plotWidth
                val xPos = when {
                    xMeasured.size <= 3 && index == 0 -> rawX
                    xMeasured.size <= 3 && index == xMeasured.lastIndex -> rawX - layout.size.width
                    else -> (rawX - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
                }
                drawText(layout, topLeft = Offset(xPos, xLabelY))
            }
        }

        if (points.isEmpty()) return@Canvas

        val rangeSpan = (yMax - yMin).takeIf { it > 0.0001f } ?: 1f
        fun toOffset(p: ChartPoint): Offset {
            val x = plotLeft + p.xFraction.coerceIn(0f, 1f) * plotWidth
            val normY = ((p.yValue - yMin) / rangeSpan).coerceIn(0f, 1f)
            val y = plotBottom - normY * plotHeight
            return Offset(x, y)
        }

        val mapped = points.map(::toOffset)
        buildCurvePath(linePath, mapped, smoothCurve)

        // Area fill
        if (areaFillStyle != ChartAreaFillStyle.NONE && mapped.size >= 2) {
            areaPath.reset()
            areaPath.addPath(linePath)
            areaPath.lineTo(mapped.last().x, plotBottom)
            areaPath.lineTo(mapped.first().x, plotBottom)
            areaPath.close()

            when (areaFillStyle) {
                ChartAreaFillStyle.FLAT_12_PERCENT -> {
                    drawPath(areaPath, color = lineColor.copy(alpha = 0.12f))
                }
                ChartAreaFillStyle.VERTICAL_GRADIENT -> {
                    drawPath(
                        areaPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                lineColor.copy(alpha = 0.22f),
                                lineColor.copy(alpha = 0.0f),
                            ),
                            startY = plotTop,
                            endY = plotBottom,
                        ),
                    )
                }
                ChartAreaFillStyle.NONE -> Unit
            }
        }

        // Projected dashed tail
        if (projectedTail.size >= 2) {
            val tailMapped = projectedTail.map(::toOffset)
            buildCurvePath(tailPath, tailMapped, smoothCurve)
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

        // Main stroke
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(
                width = with(density) { lineWidth.toPx() },
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )

        // Endpoint dot + badge or marker label
        if (showEndpointDot && mapped.isNotEmpty()) {
            val last = mapped.last()
            val dotRadius = with(density) { 4.5.dp.toPx() }
            drawCircle(color = lineColor, radius = dotRadius, center = last)

            if (markerMeasured != null) {
                val mx = (last.x - markerMeasured.size.width / 2f)
                    .coerceIn(plotLeft, plotRight - markerMeasured.size.width)
                val my = (last.y - markerMeasured.size.height - with(density) { 8.dp.toPx() })
                    .coerceAtLeast(0f)
                drawText(markerMeasured, topLeft = Offset(mx, my))
            }

            if (endpointBadgeMeasured != null) {
                val padH = with(density) { 8.dp.toPx() }
                val padV = with(density) { 4.dp.toPx() }
                val badgeW = endpointBadgeMeasured.size.width + padH * 2
                val badgeH = endpointBadgeMeasured.size.height + padV * 2
                val badgeX = (last.x - badgeW - with(density) { 6.dp.toPx() })
                    .coerceIn(plotLeft, plotRight - badgeW)
                val placeAbove = last.y > (plotTop + plotHeight * 0.65f)
                val badgeY = if (placeAbove) {
                    (last.y - badgeH - with(density) { 10.dp.toPx() }).coerceAtLeast(plotTop)
                } else {
                    (last.y + with(density) { 10.dp.toPx() }).coerceAtMost(plotBottom - badgeH)
                }
                drawRoundRect(
                    color = colors.surfaceRaised,
                    topLeft = Offset(badgeX, badgeY),
                    size = Size(badgeW, badgeH),
                    cornerRadius = CornerRadius(badgeH / 2f, badgeH / 2f),
                )
                drawRoundRect(
                    color = colors.outline,
                    topLeft = Offset(badgeX, badgeY),
                    size = Size(badgeW, badgeH),
                    cornerRadius = CornerRadius(badgeH / 2f, badgeH / 2f),
                    style = Stroke(width = with(density) { 1.dp.toPx() }),
                )
                drawText(
                    endpointBadgeMeasured,
                    topLeft = Offset(badgeX + padH, badgeY + padV),
                )
            }
        }
    }
}

/**
 * Dual-axis chart for Home Charging Profile (Fast / Taper / Trickle)
 * and Discharge Profile (Active / Mixed / Standby).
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
) {
    val colors = CellSenseTheme.colors
    val labelStyle = CellSenseTheme.typography.label
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val primaryPath = remember { Path() }
    val secondaryPath = remember { Path() }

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

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(chartHeight)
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

        val gridColor = colors.outline.copy(alpha = 0.40f)
        val stroke1dp = with(density) { 1.dp.toPx() }
        for (i in 0..3) {
            val y = plotTop + (i / 3f) * plotHeight
            drawLine(gridColor, Offset(plotLeft, y), Offset(plotRight, y), strokeWidth = stroke1dp)
        }

        // Stage labels at top
        if (stageMeasured.isNotEmpty()) {
            val stagePositions = listOf(0.18f, 0.56f, 0.88f)
            stageMeasured.forEachIndexed { i, layout ->
                val frac = stagePositions.getOrElse(i) { (i + 0.5f) / stageMeasured.size }
                val x = (plotLeft + frac * plotWidth - layout.size.width / 2f)
                    .coerceIn(plotLeft, plotRight - layout.size.width)
                drawText(layout, topLeft = Offset(x, 0f))
            }
        }

        // Left & Right Y-axis labels (top & bottom)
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

        // X-axis labels
        if (xMeasured.isNotEmpty()) {
            val xY = plotBottom + with(density) { 6.dp.toPx() }
            xMeasured.forEachIndexed { idx, layout ->
                val frac = if (xMeasured.size == 1) 0f else idx.toFloat() / (xMeasured.size - 1)
                val x = when (idx) {
                    0 -> plotLeft
                    xMeasured.lastIndex -> plotRight - layout.size.width
                    else -> (plotLeft + frac * plotWidth - layout.size.width / 2f)
                }
                drawText(layout, topLeft = Offset(x, xY))
            }
        }

        val stroke2dp = with(density) { 2.dp.toPx() }
        if (secondaryPoints.size >= 2) {
            val secSpan = (secondaryMax - secondaryMin).takeIf { it > 0.0001f } ?: 1f
            val secOffsets = secondaryPoints.map { p ->
                val x = plotLeft + p.xFraction.coerceIn(0f, 1f) * plotWidth
                val y = plotBottom - ((p.yValue - secondaryMin) / secSpan).coerceIn(0f, 1f) * plotHeight
                Offset(x, y)
            }
            buildCurvePath(secondaryPath, secOffsets, smooth = true)
            drawPath(
                path = secondaryPath,
                color = accentColor.copy(alpha = 0.50f),
                style = Stroke(width = stroke2dp, cap = StrokeCap.Round),
            )
        }

        if (primaryPoints.size >= 2) {
            val priSpan = (primaryMax - primaryMin).takeIf { it > 0.0001f } ?: 1f
            val priOffsets = primaryPoints.map { p ->
                val x = plotLeft + p.xFraction.coerceIn(0f, 1f) * plotWidth
                val y = plotBottom - ((p.yValue - primaryMin) / priSpan).coerceIn(0f, 1f) * plotHeight
                Offset(x, y)
            }
            buildCurvePath(primaryPath, priOffsets, smooth = true)
            drawPath(
                path = primaryPath,
                color = accentColor,
                style = Stroke(width = stroke2dp, cap = StrokeCap.Round),
            )
        }
    }
}

/**
 * Interactive History chart with vertical amber charging bands (14% alpha),
 * flat 12% area fill, dashed cursor line, and touch scrubbing.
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
    chartHeight: Dp = 172.dp,
) {
    val colors = CellSenseTheme.colors
    val labelStyle = CellSenseTheme.typography.label
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val linePath = remember { Path() }
    val areaPath = remember { Path() }
    val tailLinePath = remember { Path() }
    val tailAreaPath = remember { Path() }
    val cursorDash = remember { PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f) }

    val yMeasured = remember(yLabels, labelStyle, colors.onSurfaceMuted) {
        yLabels.map { textMeasurer.measure(it, labelStyle.copy(color = colors.onSurfaceMuted)) }
    }
    val xMeasured = remember(xLabels, labelStyle, colors.onSurfaceMuted) {
        xLabels.map { textMeasurer.measure(it, labelStyle.copy(color = colors.onSurfaceMuted)) }
    }
    val maxYWidth = remember(yMeasured) { yMeasured.maxOfOrNull { it.size.width }?.toFloat() ?: 0f }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(chartHeight)
            .pointerInput(points, maxYWidth) {
                val axisPad = 8.dp.toPx()
                val plotLeft = maxYWidth + axisPad
                val plotRight = (size.width - 4.dp.toPx()).coerceAtLeast(plotLeft + 20f)
                val plotSpan = (plotRight - plotLeft).coerceAtLeast(1f)
                detectTapGestures { offset ->
                    if (points.isEmpty()) return@detectTapGestures
                    val frac = ((offset.x - plotLeft) / plotSpan).coerceIn(0f, 1f)
                    onPointSelected(findNearestPointIndex(points, frac))
                }
            }
            .pointerInput(points, maxYWidth) {
                val axisPad = 8.dp.toPx()
                val plotLeft = maxYWidth + axisPad
                val plotRight = (size.width - 4.dp.toPx()).coerceAtLeast(plotLeft + 20f)
                val plotSpan = (plotRight - plotLeft).coerceAtLeast(1f)
                detectHorizontalDragGestures { change, _ ->
                    if (points.isEmpty()) return@detectHorizontalDragGestures
                    val frac = ((change.position.x - plotLeft) / plotSpan).coerceIn(0f, 1f)
                    onPointSelected(findNearestPointIndex(points, frac))
                }
            }
            .semantics { contentDescription = accessibilityLabel },
    ) {
        val axisPad = with(density) { 8.dp.toPx() }
        val plotLeft = maxYWidth + axisPad
        val plotRight = (size.width - with(density) { 4.dp.toPx() }).coerceAtLeast(plotLeft + 20f)
        val plotTop = with(density) { 12.dp.toPx() }
        val plotBottom = (size.height - with(density) { 24.dp.toPx() }).coerceAtLeast(plotTop + 10f)
        val plotWidth = plotRight - plotLeft
        val plotHeight = plotBottom - plotTop

        // Charging period vertical bands (14% opacity)
        chargingBands.forEach { band ->
            val bx = plotLeft + band.startFraction.coerceIn(0f, 1f) * plotWidth
            val bw = ((band.endFraction - band.startFraction).coerceAtLeast(0.01f) * plotWidth)
                .coerceAtMost(plotRight - bx)
            if (bw > 0f) {
                drawRect(
                    color = chargingBandColor.copy(alpha = 0.14f),
                    topLeft = Offset(bx, plotTop),
                    size = Size(bw, plotHeight),
                )
            }
        }

        // Horizontal gridlines (5 lines matching 0%, 25%, 50%, 75%, 100%)
        val gridColor = colors.outline.copy(alpha = 0.35f)
        val stroke1dp = with(density) { 1.dp.toPx() }
        for (i in 0..4) {
            val y = plotTop + (i / 4f) * plotHeight
            drawLine(gridColor, Offset(plotLeft, y), Offset(plotRight, y), strokeWidth = stroke1dp)
        }

        // Y-axis labels
        yMeasured.forEachIndexed { index, layout ->
            val frac = index.toFloat() / (yMeasured.size - 1).coerceAtLeast(1)
            val y = (plotTop + frac * plotHeight - layout.size.height / 2f).coerceIn(0f, size.height - layout.size.height)
            drawText(layout, topLeft = Offset((plotLeft - axisPad - layout.size.width).coerceAtLeast(0f), y))
        }

        // X-axis labels
        if (xMeasured.isNotEmpty()) {
            val xY = plotBottom + with(density) { 6.dp.toPx() }
            xMeasured.forEachIndexed { index, layout ->
                val frac = if (xMeasured.size == 1) 0f else index.toFloat() / (xMeasured.size - 1)
                val x = when (index) {
                    0 -> plotLeft
                    xMeasured.lastIndex -> plotRight - layout.size.width
                    else -> (plotLeft + frac * plotWidth - layout.size.width / 2f)
                }
                drawText(layout, topLeft = Offset(x, xY))
            }
        }

        if (points.isEmpty()) return@Canvas

        val span = (yMax - yMin).takeIf { it > 0.0001f } ?: 1f
        val mapped = points.map { p ->
            val x = plotLeft + p.xFraction.coerceIn(0f, 1f) * plotWidth
            val y = plotBottom - ((p.yValue - yMin) / span).coerceIn(0f, 1f) * plotHeight
            Offset(x, y)
        }

        val idx = (selectedIndex ?: mapped.lastIndex).coerceIn(0, mapped.lastIndex)
        val activeMapped = mapped.subList(0, idx + 1)
        val tailMapped = mapped.subList(idx, mapped.size)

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
                    colors = listOf(
                        lineColor.copy(alpha = 0.20f),
                        lineColor.copy(alpha = 0.02f),
                    ),
                    startY = plotTop,
                    endY = plotBottom,
                ),
            )
            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(
                    width = with(density) { 2.2.dp.toPx() },
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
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
                color = lineColor.copy(alpha = 0.28f),
                style = Stroke(
                    width = with(density) { 2.dp.toPx() },
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        }

        val sel = mapped[idx]
        drawLine(
            color = colors.onSurfaceMuted.copy(alpha = 0.55f),
            start = Offset(sel.x, plotTop),
            end = Offset(sel.x, plotBottom),
            strokeWidth = stroke1dp,
            pathEffect = cursorDash,
        )
        drawCircle(
            color = lineColor.copy(alpha = 0.22f),
            radius = with(density) { 8.dp.toPx() },
            center = sel,
        )
        drawCircle(
            color = lineColor,
            radius = with(density) { 4.2.dp.toPx() },
            center = sel,
        )
    }
}

/**
 * Stepped area chart for 0.1°C resolution battery temperature telemetry.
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
    chartHeight: Dp = 156.dp,
) {
    val colors = CellSenseTheme.colors
    val labelStyle = CellSenseTheme.typography.label
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current

    val linePath = remember { Path() }
    val areaPath = remember { Path() }

    val topMeasured = remember(yMaxLabel, labelStyle, colors.onSurfaceMuted) {
        textMeasurer.measure(yMaxLabel, labelStyle.copy(color = colors.onSurfaceMuted))
    }
    val botMeasured = remember(yMinLabel, labelStyle, colors.onSurfaceMuted) {
        textMeasurer.measure(yMinLabel, labelStyle.copy(color = colors.onSurfaceMuted))
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(chartHeight)
            .semantics { contentDescription = accessibilityLabel },
    ) {
        val leftPad = maxOf(topMeasured.size.width, botMeasured.size.width) + with(density) { 8.dp.toPx() }
        val plotLeft = leftPad
        val plotRight = size.width - with(density) { 4.dp.toPx() }
        val plotTop = with(density) { 8.dp.toPx() }
        val plotBottom = size.height - with(density) { 8.dp.toPx() }
        val plotWidth = (plotRight - plotLeft).coerceAtLeast(10f)
        val plotHeight = (plotBottom - plotTop).coerceAtLeast(10f)

        drawText(topMeasured, topLeft = Offset(0f, plotTop - topMeasured.size.height / 4f))
        drawText(botMeasured, topLeft = Offset(0f, plotBottom - botMeasured.size.height))

        if (points.isEmpty()) return@Canvas
        val span = (yMax - yMin).takeIf { it > 0.0001f } ?: 1f
        val mapped = points.map { p ->
            val x = plotLeft + p.xFraction.coerceIn(0f, 1f) * plotWidth
            val y = plotBottom - ((p.yValue - yMin) / span).coerceIn(0f, 1f) * plotHeight
            Offset(x, y)
        }

        linePath.reset()
        linePath.moveTo(mapped.first().x, mapped.first().y)
        for (i in 1 until mapped.size) {
            val prev = mapped[i - 1]
            val curr = mapped[i]
            linePath.lineTo(curr.x, prev.y)
            linePath.lineTo(curr.x, curr.y)
        }

        areaPath.reset()
        areaPath.addPath(linePath)
        areaPath.lineTo(mapped.last().x, plotBottom)
        areaPath.lineTo(mapped.first().x, plotBottom)
        areaPath.close()

        drawPath(
            path = areaPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.22f), lineColor.copy(alpha = 0.0f)),
                startY = plotTop,
                endY = plotBottom,
            ),
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(
                width = with(density) { 2.5.dp.toPx() },
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

/**
 * 7-day screen-on time bar chart matching Usage.html.
 */
@Composable
fun DailyBarChart(
    entries: ImmutableList<DailyBarEntry>,
    selectedIndex: Int,
    onBarSelected: (Int) -> Unit,
    barColor: Color,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(116.dp),
        ) {
            // 4 horizontal gridlines
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                repeat(4) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.outline.copy(alpha = 0.4f)),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                entries.forEachIndexed { index, entry ->
                    val isSelected = index == selectedIndex
                    val interactionSource = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                role = Role.Button,
                                onClick = { onBarSelected(index) },
                            )
                            .semantics {
                                selected = isSelected
                                contentDescription = "${entry.dayLabel}: ${entry.valueText}"
                            },
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(entry.fraction.coerceIn(0.06f, 1f))
                                .clip(CellSenseTheme.shapes.barTop)
                                .background(barColor.copy(alpha = if (isSelected) 1f else 0.42f)),
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            entries.forEachIndexed { index, entry ->
                val isSelected = index == selectedIndex
                Text(
                    text = entry.shortLabel,
                    style = if (isSelected) CellSenseTheme.typography.labelStrong else CellSenseTheme.typography.label,
                    color = if (isSelected) colors.onSurface else colors.onSurfaceMuted,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

/**
 * 0°–50°C thermal spectrum bar with live vertical marker indicator.
 */
@Composable
fun ThermalGradientScaleBar(
    tempCelsius: Float,
    minLabel: String,
    maxLabel: String,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
) {
    val colors = CellSenseTheme.colors
    val markerFraction = (tempCelsius / 50f).coerceIn(0.02f, 0.98f)
    val gradientColors = remember {
        listOf(
            Color(0xFF4FC3E8),
            Color(0xFF5BD6B0),
            Color(0xFFFFB224),
            Color(0xFFFF6B6B),
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = accessibilityLabel },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp),
        ) {
            val barHeight = size.height
            val markerX = (markerFraction * size.width)
                .coerceIn(6.dp.toPx(), (size.width - 6.dp.toPx()).coerceAtLeast(6.dp.toPx()))

            drawRoundRect(
                brush = Brush.horizontalGradient(
                    0.0f to gradientColors[0],
                    0.42f to gradientColors[1],
                    0.72f to gradientColors[2],
                    1.0f to gradientColors[3],
                ),
                topLeft = Offset.Zero,
                size = Size(size.width, barHeight),
                cornerRadius = CornerRadius(barHeight / 2f, barHeight / 2f),
            )

            val casingWidth = 5.dp.toPx()
            val casingHeight = (barHeight - 4.dp.toPx()).coerceAtLeast(6.dp.toPx())
            drawRoundRect(
                color = colors.background.copy(alpha = 0.78f),
                topLeft = Offset(markerX - casingWidth / 2f, (barHeight - casingHeight) / 2f),
                size = Size(casingWidth, casingHeight),
                cornerRadius = CornerRadius(casingWidth / 2f, casingWidth / 2f),
            )

            val needleWidth = 2.5.dp.toPx()
            val needleHeight = (barHeight - 6.dp.toPx()).coerceAtLeast(4.dp.toPx())
            drawRoundRect(
                color = colors.onSurface,
                topLeft = Offset(markerX - needleWidth / 2f, (barHeight - needleHeight) / 2f),
                size = Size(needleWidth, needleHeight),
                cornerRadius = CornerRadius(needleWidth / 2f, needleWidth / 2f),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = minLabel, style = CellSenseTheme.typography.label, color = colors.onSurfaceMuted)
            Text(text = maxLabel, style = CellSenseTheme.typography.label, color = colors.onSurfaceMuted)
        }
    }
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

@Preview(showBackground = true, backgroundColor = 0xFF0D1B24)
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
            yAxisPosition = ChartAxisPosition.RIGHT,
            areaFillStyle = ChartAreaFillStyle.NONE,
            endpointBadgeText = "4.02 V",
            accessibilityLabel = "Voltage preview chart",
        )
    }
}
