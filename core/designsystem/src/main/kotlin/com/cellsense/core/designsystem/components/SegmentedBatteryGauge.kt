package com.cellsense.core.designsystem.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cellsense.core.designsystem.theme.CellSenseMotion
import com.cellsense.core.designsystem.theme.CellSenseTheme
import com.cellsense.core.designsystem.theme.CellSenseThemeMode

/**
 * 20-segment laboratory battery charge gauge (5% per segment) matching the Google Stitch
 * hero visualization. Draws directly on Canvas without per-segment Composable overhead.
 */
@Composable
fun SegmentedBatteryGauge(
    levelPercent: Float,
    fillColor: Color,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    isCharging: Boolean = false,
    animate: Boolean = true,
    trackColor: Color = CellSenseTheme.colors.outline,
    segmentCount: Int = 20,
) {
    val clampedLevel = levelPercent.coerceIn(0f, 100f)
    val reducedMotion = CellSenseTheme.isReducedMotion
    val animatedLevel by animateFloatAsState(
        targetValue = clampedLevel,
        animationSpec = tween(
            durationMillis = if (reducedMotion) 0 else CellSenseMotion.GAUGE_FILL_MS,
            easing = FastOutSlowInEasing,
        ),
        label = "SegmentedBatteryGaugeLevel",
    )

    val sweepPhaseState: State<Float>? = if (isCharging && animate && !reducedMotion) {
        val infiniteTransition = rememberInfiniteTransition(label = "ChargingGaugePulse")
        infiniteTransition.animateFloat(
            initialValue = -0.25f,
            targetValue = 1.25f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "ChargingSweepPhase",
        )
    } else {
        null
    }

    val clipPath = remember { Path() }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(14.dp)
            .semantics {
                contentDescription = accessibilityLabel
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = clampedLevel,
                    range = 0f..100f,
                    steps = segmentCount,
                )
            },
    ) {
        val gapPx = 4.dp.toPx()
        val cornerPx = 3.dp.toPx()
        val totalGap = gapPx * (segmentCount - 1)
        val segmentWidth = ((size.width - totalGap) / segmentCount).coerceAtLeast(1f)
        val percentPerSegment = 100f / segmentCount
        val sweep = sweepPhaseState?.value
        val activeSpanFraction = (animatedLevel / 100f).coerceAtLeast(0.05f)
        val frontierIndex = (animatedLevel / percentPerSegment).toInt().coerceIn(0, segmentCount - 1)

        for (index in 0 until segmentCount) {
            val left = index * (segmentWidth + gapPx)
            val segmentStartPct = index * percentPerSegment
            val fillFraction = ((animatedLevel - segmentStartPct) / percentPerSegment).coerceIn(0f, 1f)

            drawRoundRect(
                color = trackColor,
                topLeft = Offset(left, 0f),
                size = Size(segmentWidth, size.height),
                cornerRadius = CornerRadius(cornerPx, cornerPx),
            )

            // Smooth directional charging pulse across filled segments and active frontier cell
            val segmentColor = if (sweep != null && fillFraction > 0f) {
                val segNorm = ((index + 0.5f) / segmentCount) / activeSpanFraction
                val dist = kotlin.math.abs(segNorm - sweep)
                val t = (1f - (dist / 0.24f)).coerceIn(0f, 1f)
                val smooth = t * t * (3f - 2f * t)
                lerp(fillColor, Color.White, smooth * 0.42f)
            } else {
                fillColor
            }

            if (sweep != null && index == frontierIndex && animatedLevel < 99.5f && fillFraction < 0.999f) {
                val frontierPhase = (1f - kotlin.math.abs(sweep - 0.9f) / 0.45f).coerceIn(0f, 1f)
                val smoothFrontier = frontierPhase * frontierPhase * (3f - 2f * frontierPhase)
                drawRoundRect(
                    color = fillColor.copy(alpha = 0.16f + 0.24f * smoothFrontier),
                    topLeft = Offset(left, 0f),
                    size = Size(segmentWidth, size.height),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                )
            }

            if (fillFraction > 0f) {
                if (fillFraction >= 0.999f) {
                    drawRoundRect(
                        color = segmentColor,
                        topLeft = Offset(left, 0f),
                        size = Size(segmentWidth, size.height),
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                    )
                } else {
                    clipPath.reset()
                    clipPath.addRoundRect(
                        RoundRect(
                            rect = Rect(left, 0f, left + segmentWidth, size.height),
                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                        ),
                    )
                    clipPath(clipPath) {
                        drawRect(
                            color = segmentColor,
                            topLeft = Offset(left, 0f),
                            size = Size(segmentWidth * fillFraction, size.height),
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0D1B24)
@Composable
private fun SegmentedBatteryGaugeChargingPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.DARK, reducedMotionOverride = true) {
        SegmentedBatteryGauge(
            levelPercent = 72f,
            fillColor = CellSenseTheme.colors.chargeFill,
            accessibilityLabel = "Battery charge 72 percent",
            isCharging = true,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFEEF3F6)
@Composable
private fun SegmentedBatteryGaugeDischargingPreview() {
    CellSenseTheme(themeMode = CellSenseThemeMode.LIGHT, reducedMotionOverride = true) {
        SegmentedBatteryGauge(
            levelPercent = 58f,
            fillColor = CellSenseTheme.colors.discharge,
            accessibilityLabel = "Battery charge 58 percent",
        )
    }
}
