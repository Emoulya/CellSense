package com.cellsense.feature.sessions

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.designsystem.components.ChartPoint
import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.repository.SettingsRepository
import com.cellsense.core.model.BatteryHealthTier
import com.cellsense.core.model.ThermalCondition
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
import javax.inject.Inject
import kotlin.math.ceil
import kotlin.math.floor

@Immutable
data class HealthUiState(
    val healthPercent: Int? = null,
    val tier: BatteryHealthTier = BatteryHealthTier.CALIBRATING,
    val estimatedCapacityMah: Int? = null,
    val designCapacityMah: Int? = null,
    val needsDesignCapacitySetup: Boolean = false,
    val chargeCycles: Int = 0,
    val measuredAtPct: Int = 100,
    val lastMeasuredLabel: String? = null,
    val reportedCondition: ThermalCondition = ThermalCondition.GOOD,
    val validSessionCount: Int = 0,
    val trendPoints: ImmutableList<ChartPoint> = persistentListOf(),
    val trendYMin: Float = 75f,
    val trendYMax: Float = 100f,
    val trendYLabels: ImmutableList<String> = persistentListOf("100%", "75%"),
    val trendXLabels: ImmutableList<String> = persistentListOf(),
)

@HiltViewModel
class HealthViewModel @Inject constructor(
    sessionRepository: SessionRepository,
    settingsRepository: SettingsRepository,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    val uiState: StateFlow<HealthUiState> = combine(
        sessionRepository.observeHealthSummary(),
        settingsRepository.userPreferences,
    ) { summary, prefs ->
            val locale = Locale.forLanguageTag(prefs.language.tag)
            val zone = ZoneId.systemDefault()
            val dtFmt = DateTimeFormatter.ofPattern("d MMM, HH:mm", locale)
            val shortFmt = DateTimeFormatter.ofPattern("d MMM", locale)

            val lastLabel = summary.lastMeasuredTimeMs?.let { ts ->
                dtFmt.format(Instant.ofEpochMilli(ts).atZone(zone))
            }

            val trend = summary.historyTrend
                .filter { it.healthPercent > 0 }
                .sortedBy { it.timestampMs }
            val trendPoints = if (trend.size >= 2) {
                val minT = trend.first().timestampMs
                val maxT = trend.last().timestampMs
                val span = (maxT - minT).toFloat().coerceAtLeast(1f)
                trend.map { m ->
                    ChartPoint(
                        xFraction = ((m.timestampMs - minT) / span).coerceIn(0f, 1f),
                        yValue = m.healthPercent.toFloat(),
                    )
                }.toImmutableList()
            } else {
                persistentListOf()
            }

            val (tMin, tMax) = if (trendPoints.isNotEmpty()) {
                val lo = (floor((trendPoints.minOf { it.yValue } - 2f) / 5f) * 5f).coerceIn(0f, 95f)
                val hi = (ceil((trendPoints.maxOf { it.yValue } + 2f) / 5f) * 5f).coerceIn(lo + 5f, 100f)
                lo to hi
            } else {
                75f to 100f
            }

            val trendX = if (trend.size >= 2) {
                persistentListOf(
                    shortFmt.format(Instant.ofEpochMilli(trend.first().timestampMs).atZone(zone)),
                    shortFmt.format(Instant.ofEpochMilli(trend.last().timestampMs).atZone(zone)),
                )
            } else {
                persistentListOf()
            }

            HealthUiState(
                healthPercent = summary.healthPercent,
                tier = summary.tier,
                estimatedCapacityMah = summary.estimatedCapacityMah,
                designCapacityMah = summary.designCapacityMah,
                needsDesignCapacitySetup = summary.designCapacityMah == null,
                chargeCycles = summary.chargeCycles,
                measuredAtPct = summary.measuredAtPct,
                lastMeasuredLabel = lastLabel,
                reportedCondition = summary.reportedCondition,
                validSessionCount = summary.validSessionCount,
                trendPoints = trendPoints,
                trendYMin = tMin,
                trendYMax = tMax,
                trendYLabels = persistentListOf("${tMax.toInt()}%", "${tMin.toInt()}%"),
                trendXLabels = trendX,
            )
        }
            .flowOn(defaultDispatcher)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
                initialValue = HealthUiState(),
            )
}
