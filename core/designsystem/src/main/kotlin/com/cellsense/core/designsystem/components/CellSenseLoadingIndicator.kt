package com.cellsense.core.designsystem.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cellsense.core.designsystem.theme.CellSenseTheme
import kotlin.math.min

private const val LOADER_VIEWBOX_SIZE = 108f
private const val LOADER_DURATION_MS = 1500
private const val ORB_BASE_CENTER_X = 66.72f
private const val ORB_CENTER_Y = 54.0f
private const val HALO_CENTER_X = 54.0f
private const val HALO_CENTER_Y = 54.0f
private const val ORB_RADIUS = 5.83f

private val RingEasing = CubicBezierEasing(0.45f, 0f, 0.25f, 1f)
private val SegmentEasing = CubicBezierEasing(0.34f, 1.45f, 0.64f, 1f)
private val OrbEasing = CubicBezierEasing(0.34f, 1.25f, 0.5f, 1f)
private val HaloEasing = CubicBezierEasing(0f, 0f, 0.58f, 1f)

@Immutable
private data class SegmentSpec(
    val pathData: String,
    val ux: Float,
    val uy: Float,
    val advanceMs: Float,
)

private val SEGMENT_SPECS = listOf(
    SegmentSpec(
        pathData = "M 70.74 64.41 L 78.10 70.05 A 1.72 1.72 0 0 1 78.30 72.52 A 28.09 28.09 0 0 1 62.66 81.55 A 1.72 1.72 0 0 1 60.62 80.14 L 59.41 70.95 A 1.72 1.72 0 0 1 60.71 68.96 A 15.37 15.37 0 0 0 68.37 64.54 A 1.72 1.72 0 0 1 70.74 64.41 Z",
        ux = 0.5f,
        uy = 0.866f,
        advanceMs = 0f,
    ),
    SegmentSpec(
        pathData = "M 54.95 70.95 L 53.74 80.14 A 1.72 1.72 0 0 1 51.70 81.55 A 28.09 28.09 0 0 1 36.06 72.52 A 1.72 1.72 0 0 1 36.26 70.05 L 43.62 64.41 A 1.72 1.72 0 0 1 45.99 64.54 A 15.37 15.37 0 0 0 53.65 68.96 A 1.72 1.72 0 0 1 54.95 70.95 Z",
        ux = -0.5f,
        uy = 0.866f,
        advanceMs = 40f,
    ),
    SegmentSpec(
        pathData = "M 41.39 60.54 L 32.82 64.09 A 1.72 1.72 0 0 1 30.58 63.03 A 28.09 28.09 0 0 1 30.58 44.97 A 1.72 1.72 0 0 1 32.82 43.91 L 41.39 47.46 A 1.72 1.72 0 0 1 42.46 49.58 A 15.37 15.37 0 0 0 42.46 58.42 A 1.72 1.72 0 0 1 41.39 60.54 Z",
        ux = -1.0f,
        uy = 0.0f,
        advanceMs = 70f,
    ),
    SegmentSpec(
        pathData = "M 43.62 43.59 L 36.26 37.95 A 1.72 1.72 0 0 1 36.06 35.48 A 28.09 28.09 0 0 1 51.70 26.45 A 1.72 1.72 0 0 1 53.74 27.86 L 54.95 37.05 A 1.72 1.72 0 0 1 53.65 39.04 A 15.37 15.37 0 0 0 45.99 43.46 A 1.72 1.72 0 0 1 43.62 43.59 Z",
        ux = -0.5f,
        uy = -0.866f,
        advanceMs = 110f,
    ),
    SegmentSpec(
        pathData = "M 59.41 37.05 L 60.62 27.86 A 1.72 1.72 0 0 1 62.66 26.45 A 28.09 28.09 0 0 1 78.30 35.48 A 1.72 1.72 0 0 1 78.10 37.95 L 70.74 43.59 A 1.72 1.72 0 0 1 68.37 43.46 A 15.37 15.37 0 0 0 60.71 39.04 A 1.72 1.72 0 0 1 59.41 37.05 Z",
        ux = 0.5f,
        uy = -0.866f,
        advanceMs = 150f,
    ),
)

private val RING_ROT_KEYS = floatArrayOf(0f, 0.22f, 0.58f, 0.84f, 1f)
private val RING_ROT_VALS = floatArrayOf(0f, -9f, 11f, -2f, 0f)

private val SEG_KEYS = floatArrayOf(0f, 0.34f, 0.43f, 0.58f, 0.78f, 0.92f, 1f)
private val SEG_RADIAL_VALS = floatArrayOf(0f, 0f, -1.8f, 6.4f, -1.1f, 0f, 0f)
private val SEG_SCALE_VALS = floatArrayOf(1f, 1f, 0.96f, 1.06f, 0.99f, 1f, 1f)
private val SEG_ALPHA_VALS = floatArrayOf(0.72f, 0.72f, 0.85f, 1f, 0.78f, 0.72f, 0.72f)

private val ORB_KEYS = floatArrayOf(0f, 0.12f, 0.30f, 0.43f, 0.52f, 0.76f, 0.88f, 1f)
private val ORB_TX_VALS = floatArrayOf(0f, 2.4f, -12.72f, -12.72f, -12.72f, 2.2f, -0.6f, 0f)
private val ORB_SX_VALS = floatArrayOf(1f, 0.88f, 1.18f, 0.84f, 1.26f, 0.92f, 1.03f, 1f)
private val ORB_SY_VALS = floatArrayOf(1f, 1.12f, 1.18f, 0.84f, 1.26f, 1.08f, 0.97f, 1f)
private val ORB_GLOW_ALPHA_VALS = floatArrayOf(0f, 0f, 0.55f, 0.35f, 0.60f, 0f, 0f, 0f)
private val ORB_GLOW_RADIUS_VALS = floatArrayOf(0f, 0f, 7f, 5f, 11f, 0f, 0f, 0f)

private val HALO_KEYS = floatArrayOf(0f, 0.46f, 0.52f, 0.78f, 1f)
private val HALO_SCALE_VALS = floatArrayOf(0.8f, 0.8f, 1.3f, 5.1f, 5.1f)
private val HALO_ALPHA_VALS = floatArrayOf(0f, 0f, 0.7f, 0f, 0f)
private val HALO_STROKE_VALS = floatArrayOf(2.5f, 2.5f, 2.0f, 0.5f, 0.5f)

private val LoaderSegmentDarkColor = Color(0xFFEDEDED)
private val LoaderSegmentLightColor = Color(0xFF27272A)
private val LoaderOrbAmberColor = Color(0xFFFFB224)

@Immutable
private data class ParsedLoaderSegment(
    val path: Path,
    val center: Offset,
    val spec: SegmentSpec,
)

/**
 * Native Jetpack Compose animation replicating the CellSense Gauge-C & kinetic orb loader
 * (`icon_loadingState_for_bgDark.html` and `icon_loadingState_for_bgLight.html`).
 */
@Composable
fun CellSenseLoadingIndicator(
    isDarkBackdrop: Boolean,
    accessibilityLabel: String,
    modifier: Modifier = Modifier,
    indicatorSize: Dp = 140.dp,
    animate: Boolean = !CellSenseTheme.isReducedMotion,
    staticProgress: Float = 0.52f,
) {
    val parsedSegments = remember {
        val parser = PathParser()
        SEGMENT_SPECS.map { spec ->
            val path = parser.parsePathString(spec.pathData).toPath()
            ParsedLoaderSegment(
                path = path,
                center = path.getBounds().center,
                spec = spec,
            )
        }
    }

    val elapsedMs: Float = if (animate) {
        val transition = rememberInfiniteTransition(label = "CellSenseLoaderTransition")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = LOADER_DURATION_MS.toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = LOADER_DURATION_MS, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "CellSenseLoaderElapsedMs",
        )
        value
    } else {
        staticProgress.coerceIn(0f, 1f) * LOADER_DURATION_MS
    }

    val segmentBaseColor = if (isDarkBackdrop) LoaderSegmentDarkColor else LoaderSegmentLightColor

    Canvas(
        modifier = modifier
            .size(indicatorSize)
            .semantics {
                contentDescription = accessibilityLabel
                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            },
    ) {
        val canvasMin = min(size.width, size.height)
        val uniformScale = canvasMin / LOADER_VIEWBOX_SIZE
        val offsetX = (size.width - LOADER_VIEWBOX_SIZE * uniformScale) / 2f
        val offsetY = (size.height - LOADER_VIEWBOX_SIZE * uniformScale) / 2f
        val masterPhase = (elapsedMs / LOADER_DURATION_MS).coerceIn(0f, 1f)

        withTransform({
            translate(left = offsetX, top = offsetY)
            scale(scaleX = uniformScale, scaleY = uniformScale, pivot = Offset.Zero)
        }) {
            // 1. Expanding Amber Halo behind the ring
            val haloAlpha = sampleKeyframes(masterPhase, HALO_KEYS, HALO_ALPHA_VALS, HaloEasing).coerceIn(0f, 1f)
            if (haloAlpha > 0.005f) {
                val haloScale = sampleKeyframes(masterPhase, HALO_KEYS, HALO_SCALE_VALS, HaloEasing)
                val haloStroke = sampleKeyframes(masterPhase, HALO_KEYS, HALO_STROKE_VALS, HaloEasing)
                withTransform({
                    scale(scaleX = haloScale, scaleY = haloScale, pivot = Offset(HALO_CENTER_X, HALO_CENTER_Y))
                }) {
                    drawCircle(
                        color = LoaderOrbAmberColor.copy(alpha = haloAlpha),
                        radius = ORB_RADIUS,
                        center = Offset(HALO_CENTER_X, HALO_CENTER_Y),
                        style = Stroke(width = haloStroke),
                    )
                }
            }

            // 2. Rotating Ring + Staggered Expanding Gauge Segments
            val ringRotation = sampleKeyframes(masterPhase, RING_ROT_KEYS, RING_ROT_VALS, RingEasing)
            withTransform({
                rotate(degrees = ringRotation, pivot = Offset(HALO_CENTER_X, HALO_CENTER_Y))
            }) {
                for (segment in parsedSegments) {
                    val segElapsed = (elapsedMs + segment.spec.advanceMs) % LOADER_DURATION_MS
                    val segPhase = (segElapsed / LOADER_DURATION_MS).coerceIn(0f, 1f)
                    val radialDist = sampleKeyframes(segPhase, SEG_KEYS, SEG_RADIAL_VALS, SegmentEasing)
                    val segScale = sampleKeyframes(segPhase, SEG_KEYS, SEG_SCALE_VALS, SegmentEasing)
                    val segAlpha = sampleKeyframes(segPhase, SEG_KEYS, SEG_ALPHA_VALS, SegmentEasing)
                        .coerceIn(0f, 1f)

                    withTransform({
                        translate(
                            left = segment.spec.ux * radialDist,
                            top = segment.spec.uy * radialDist,
                        )
                        scale(scaleX = segScale, scaleY = segScale, pivot = segment.center)
                    }) {
                        drawPath(
                            path = segment.path,
                            color = segmentBaseColor.copy(alpha = segAlpha),
                        )
                    }
                }
            }

            // 3. Kinetic Amber Orb with Soft Glow
            val orbTx = sampleKeyframes(masterPhase, ORB_KEYS, ORB_TX_VALS, OrbEasing)
            val orbSx = sampleKeyframes(masterPhase, ORB_KEYS, ORB_SX_VALS, OrbEasing)
            val orbSy = sampleKeyframes(masterPhase, ORB_KEYS, ORB_SY_VALS, OrbEasing)
            val orbGlowAlpha = sampleKeyframes(masterPhase, ORB_KEYS, ORB_GLOW_ALPHA_VALS, OrbEasing).coerceIn(0f, 1f)
            val orbGlowRadius = sampleKeyframes(masterPhase, ORB_KEYS, ORB_GLOW_RADIUS_VALS, OrbEasing)

            if (orbGlowAlpha > 0.01f && orbGlowRadius > 0.2f) {
                val glowCenter = Offset(ORB_BASE_CENTER_X + orbTx, ORB_CENTER_Y)
                val maxStretch = maxOf(orbSx, orbSy)
                val totalGlowR = ORB_RADIUS * maxStretch + orbGlowRadius * 1.45f
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to LoaderOrbAmberColor.copy(alpha = orbGlowAlpha * 0.55f),
                            0.55f to LoaderOrbAmberColor.copy(alpha = orbGlowAlpha * 0.24f),
                            1.0f to Color.Transparent,
                        ),
                        center = glowCenter,
                        radius = totalGlowR,
                    ),
                    radius = totalGlowR,
                    center = glowCenter,
                )
            }

            withTransform({
                translate(left = orbTx, top = 0f)
                scale(scaleX = orbSx, scaleY = orbSy, pivot = Offset(ORB_BASE_CENTER_X, ORB_CENTER_Y))
            }) {
                drawCircle(
                    color = LoaderOrbAmberColor,
                    radius = ORB_RADIUS,
                    center = Offset(ORB_BASE_CENTER_X, ORB_CENTER_Y),
                )
            }
        }
    }
}

private fun sampleKeyframes(
    phase: Float,
    keys: FloatArray,
    values: FloatArray,
    easing: Easing,
): Float {
    val p = phase.coerceIn(0f, 1f)
    for (i in 0 until keys.lastIndex) {
        val t0 = keys[i]
        val t1 = keys[i + 1]
        if (p <= t1 || i == keys.lastIndex - 1) {
            val v0 = values[i]
            val v1 = values[i + 1]
            if (v0 == v1 || t1 <= t0) return v0
            val localFraction = ((p - t0) / (t1 - t0)).coerceIn(0f, 1f)
            val eased = easing.transform(localFraction)
            return v0 + (v1 - v0) * eased
        }
    }
    return values.last()
}

@Preview(showBackground = true)
@Composable
private fun CellSenseLoadingIndicatorDarkPreview() {
    Box(
        modifier = Modifier
            .size(220.dp)
            .background(Color(0xFF141415)),
        contentAlignment = Alignment.Center,
    ) {
        CellSenseLoadingIndicator(
            isDarkBackdrop = true,
            accessibilityLabel = "Loading",
            animate = false,
            staticProgress = 0.52f,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun CellSenseLoadingIndicatorLightPreview() {
    Box(
        modifier = Modifier
            .size(220.dp)
            .background(Color(0xFFF5F5F7)),
        contentAlignment = Alignment.Center,
    ) {
        CellSenseLoadingIndicator(
            isDarkBackdrop = false,
            accessibilityLabel = "Loading",
            animate = false,
            staticProgress = 0.52f,
        )
    }
}
