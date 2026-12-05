package com.cellsense.feature.sessions

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.domain.usecase.ObserveDischargeDetailUseCase
import com.cellsense.core.domain.usecase.ObserveUserPreferencesUseCase
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.TemperatureUnit
import com.cellsense.core.ui.format.TelemetryFormatters
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

@Immutable
data class DischargeUiState(
    val hasSession: Boolean = false,
    val isOngoing: Boolean = false,
    val startDateLabel: String = "",
    val startTimeLabel: String = "",
    val endTimeLabel: String = "",
    val durationMs: Long = 0L,
    val droppedPct: Int = 0,
    val usedMah: Int = 0,
    val avgDrainPctPerHr: Float = 0f,
    val avgDrainMa: Int = 0,
    val maxTempCelsius: Float = 0f,
    val avgTempCelsius: Float = 0f,
    val screenOnDurationMs: Long = 0L,
    val screenOnDropPct: Int = 0,
    val screenOnUsedMah: Int = 0,
    val screenOnPctPerHr: Float = 0f,
    val screenOnMa: Int = 0,
    val screenOffDurationMs: Long = 0L,
    val screenOffDropPct: Int = 0,
    val screenOffUsedMah: Int = 0,
    val screenOffPctPerHr: Float = 0f,
    val screenOffMa: Int = 0,
    val tempUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    val levelPoints: ImmutableList<ChartPoint> = persistentListOf(),
    val levelYMin: Float = 0f,
    val levelYMax: Float = 100f,
    val levelYLabels: ImmutableList<String> = persistentListOf("100%", "50%", "0%"),
    val tempPoints: ImmutableList<ChartPoint> = persistentListOf(),
    val tempYMin: Float = 30f,
    val tempYMax: Float = 38f,
    val tempYLabels: ImmutableList<String> = persistentListOf("38°", "30°"),
    val xAxisEndLabel: String = "0 m",
)

@HiltViewModel(assistedFactory = DischargeViewModel.Factory::class)
class DischargeViewModel @AssistedInject constructor(
    @Assisted sessionId: Long?,
    observeDischargeDetail: ObserveDischargeDetailUseCase,
    observeUserPreferences: ObserveUserPreferencesUseCase,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(sessionId: Long?): DischargeViewModel
    }

    val uiState: StateFlow<DischargeUiState> = combine(
        observeDischargeDetail(sessionId),
        observeUserPreferences(),
    ) { detail, prefs ->
            val session = detail.session
            if (session == null) {
                return@combine DischargeUiState(tempUnit = prefs.temperatureUnit)
            }

            val locale = Locale.forLanguageTag(prefs.language.tag)
            val zone = ZoneId.systemDefault()
            val dateFmt = DateTimeFormatter.ofPattern("MMM d", locale)
            val timeFmt = DateTimeFormatter.ofPattern("HH:mm", locale)

            val nowOrEnd = if (session.isOngoing) {
                maxOf(session.endTimeMs, detail.samples.maxOfOrNull { it.timestampMs } ?: session.startTimeMs)
            } else {
                session.endTimeMs
            }
            val durationMs = (nowOrEnd - session.startTimeMs).coerceAtLeast(0L)
            val hours = durationMs / 3_600_000.0
            val dropped = (session.startLevelPct - session.endLevelPct).coerceAtLeast(0)
            val totalRatePct = if (hours > 0.01) (dropped / hours).toFloat() else 0f
            val totalRateMa = if (hours > 0.01) (session.usedMah / hours).roundToInt() else 0

            val onHours = session.screenOnDurationMs / 3_600_000.0
            val onRatePct = if (onHours > 0.005) (session.screenOnDropPct / onHours).toFloat() else 0f
            val onRateMa = if (onHours > 0.005) (session.screenOnUsedMah / onHours).roundToInt() else 0

            val offHours = session.screenOffDurationMs / 3_600_000.0
            val offRatePct = if (offHours > 0.005) (session.screenOffDropPct / offHours).toFloat() else 0f
            val offRateMa = if (offHours > 0.005) (session.screenOffUsedMah / offHours).roundToInt() else 0

            val (levelPts, levelMin, levelMax, levelLabels) = buildLevelSeries(
                samples = detail.samples,
                startMs = session.startTimeMs,
                endMs = maxOf(nowOrEnd, session.startTimeMs + 1_000L),
                startPct = session.startLevelPct,
                endPct = session.endLevelPct,
            )

            val (tempPts, tMin, tMax, tLabels) = buildTempSeries(
                samples = detail.samples,
                startMs = session.startTimeMs,
                endMs = maxOf(nowOrEnd, session.startTimeMs + 1_000L),
                avgTempC = session.avgTempC.toFloat(),
                maxTempC = session.maxTempC.toFloat(),
                tempUnit = prefs.temperatureUnit,
            )

            DischargeUiState(
                hasSession = true,
                isOngoing = session.isOngoing,
                startDateLabel = dateFmt.format(Instant.ofEpochMilli(session.startTimeMs).atZone(zone)),
                startTimeLabel = timeFmt.format(Instant.ofEpochMilli(session.startTimeMs).atZone(zone)),
                endTimeLabel = timeFmt.format(Instant.ofEpochMilli(nowOrEnd).atZone(zone)),
                durationMs = durationMs,
                droppedPct = dropped,
                usedMah = session.usedMah.roundToInt(),
                avgDrainPctPerHr = totalRatePct,
                avgDrainMa = totalRateMa,
                maxTempCelsius = session.maxTempC.toFloat(),
                avgTempCelsius = session.avgTempC.toFloat(),
                screenOnDurationMs = session.screenOnDurationMs,
                screenOnDropPct = session.screenOnDropPct,
                screenOnUsedMah = session.screenOnUsedMah.roundToInt(),
                screenOnPctPerHr = onRatePct,
                screenOnMa = onRateMa,
                screenOffDurationMs = session.screenOffDurationMs,
                screenOffDropPct = session.screenOffDropPct,
                screenOffUsedMah = session.screenOffUsedMah.roundToInt(),
                screenOffPctPerHr = offRatePct,
                screenOffMa = offRateMa,
                tempUnit = prefs.temperatureUnit,
                levelPoints = levelPts,
                levelYMin = levelMin,
                levelYMax = levelMax,
                levelYLabels = levelLabels,
                tempPoints = tempPts,
                tempYMin = tMin,
                tempYMax = tMax,
                tempYLabels = tLabels,
                xAxisEndLabel = TelemetryFormatters.formatDurationMillis(durationMs),
            )
        }
            .flowOn(defaultDispatcher)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
                initialValue = DischargeUiState(),
            )

    private fun buildLevelSeries(
        samples: List<TelemetrySample>,
        startMs: Long,
        endMs: Long,
        startPct: Int,
        endPct: Int,
    ): ChartBundle {
        val span = (endMs - startMs).toFloat().coerceAtLeast(1f)
        val sorted = samples.sortedBy { it.timestampMs }
        val pts = if (sorted.size >= 2) {
            sorted.map { s ->
                ChartPoint(
                    xFraction = ((s.timestampMs - startMs) / span).coerceIn(0f, 1f),
                    yValue = s.levelPercent.toFloat(),
                )
            }
        } else {
            listOf(
                ChartPoint(0f, startPct.toFloat()),
                ChartPoint(1f, endPct.toFloat()),
            )
        }
        val rawMin = pts.minOf { it.yValue }
        val rawMax = pts.maxOf { it.yValue }
        val lower = (floor((rawMin - 2f) / 5f) * 5f).coerceAtLeast(0f)
        var upper = (ceil((rawMax + 2f) / 5f) * 5f).coerceAtMost(100f)
        if (upper - lower < 10f) {
            upper = (lower + 10f).coerceAtMost(100f)
        }
        val step = (upper - lower) / 3f
        val labels = (0..3).map { i ->
            "${(upper - i * step).roundToInt()}%"
        }
        return ChartBundle(pts.toImmutableList(), lower, upper, labels.toImmutableList())
    }

    private fun buildTempSeries(
        samples: List<TelemetrySample>,
        startMs: Long,
        endMs: Long,
        avgTempC: Float,
        maxTempC: Float,
        tempUnit: TemperatureUnit,
    ): ChartBundle {
        val span = (endMs - startMs).toFloat().coerceAtLeast(1f)
        val sorted = samples.sortedBy { it.timestampMs }
        val pts = if (sorted.size >= 2) {
            sorted.map { s ->
                ChartPoint(
                    xFraction = ((s.timestampMs - startMs) / span).coerceIn(0f, 1f),
                    yValue = s.temperatureCelsius,
                )
            }
        } else {
            listOf(
                ChartPoint(0f, avgTempC),
                ChartPoint(1f, maxOf(avgTempC, maxTempC)),
            )
        }
        val rawMin = pts.minOf { it.yValue }
        val rawMax = pts.maxOf { it.yValue }
        val lower = floor(rawMin - 1f)
        var upper = ceil(rawMax + 1f)
        if (upper - lower < 3f) upper = lower + 3f
        val labels = listOf(
            TelemetryFormatters.formatTemperature(upper, tempUnit, decimals = 0),
            TelemetryFormatters.formatTemperature(lower, tempUnit, decimals = 0),
        )
        return ChartBundle(pts.toImmutableList(), lower, upper, labels.toImmutableList())
    }

    private data class ChartBundle(
        val points: ImmutableList<ChartPoint>,
        val yMin: Float,
        val yMax: Float,
        val labels: ImmutableList<String>,
    )
}
