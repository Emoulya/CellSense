package com.cellsense.core.domain.usecase

import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.repository.UsageRepository
import com.cellsense.core.model.AppUsageDrain
import com.cellsense.core.model.ChargingSession
import com.cellsense.core.model.DailyScreenUsage
import com.cellsense.core.model.DischargeSession
import com.cellsense.core.model.HistoryRange
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.UsageSortMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject

data class HistoryFeed(
    val samples: List<TelemetrySample>,
    val sessions: List<ChargingSession>,
)

class ObserveHistoryFeedUseCase @Inject constructor(
    private val telemetryRepository: BatteryTelemetryRepository,
    private val sessionRepository: SessionRepository,
) {
    operator fun invoke(range: HistoryRange): Flow<HistoryFeed> = combine(
        telemetryRepository.observeHistorySamples(range),
        sessionRepository.observeChargingSessions(range),
    ) { samples, sessions ->
        HistoryFeed(samples = samples, sessions = sessions)
    }
}

data class DischargeDetailData(
    val session: DischargeSession?,
    val samples: List<TelemetrySample>,
)

class ObserveDischargeDetailUseCase @Inject constructor(
    private val sessionRepository: SessionRepository,
    private val telemetryRepository: BatteryTelemetryRepository,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(sessionId: Long?): Flow<DischargeDetailData> {
        return sessionRepository.observeDischargeSession(sessionId).flatMapLatest { session ->
            if (session == null) {
                flowOf(DischargeDetailData(session = null, samples = emptyList()))
            } else {
                val endBound = if (session.isOngoing) {
                    Long.MAX_VALUE
                } else {
                    maxOf(session.endTimeMs, session.startTimeMs + 1_000L)
                }
                telemetryRepository.observeSamplesBetween(session.startTimeMs, endBound)
                    .map { samples ->
                        DischargeDetailData(
                            session = session,
                            samples = samples,
                        )
                    }
            }
        }
    }
}

data class UsageDashboardFeed(
    val dailyScreenUsage: List<DailyScreenUsage>,
    val apps: List<AppUsageDrain>,
    val hasUsagePermission: Boolean,
)

class ObserveUsageDashboardUseCase @Inject constructor(
    private val usageRepository: UsageRepository,
) {
    fun hasUsagePermission(): Boolean = usageRepository.hasUsageAccessPermission()

    suspend fun refreshSystemUsage(days: Int = 7) {
        usageRepository.refreshSystemUsageSnapshot(days)
    }

    operator fun invoke(
        sortMode: UsageSortMode,
        selectedEpochDay: Long? = null,
    ): Flow<UsageDashboardFeed> {
        val appsFlow = if (selectedEpochDay != null) {
            usageRepository.observeAppUsageBreakdownForDay(selectedEpochDay)
        } else {
            usageRepository.observeAppUsageBreakdown(days = 7)
        }
        return combine(
            usageRepository.observeDailyScreenUsage(days = 7),
            appsFlow,
        ) { daily, apps ->
            val sortedApps = when (sortMode) {
                UsageSortMode.BY_BATTERY -> apps.sortedWith(
                    compareByDescending<AppUsageDrain> { !it.isOutlier }
                        .thenByDescending { it.estimatedMah > 0.0 || it.measuredMah > 0.0 }
                        .thenByDescending { if (it.isOutlier) -1.0 else maxOf(it.estimatedMah, it.measuredMah) }
                        .thenByDescending { it.foregroundMs },
                )
                UsageSortMode.BY_TIME -> apps.sortedWith(
                    compareByDescending<AppUsageDrain> { it.foregroundMs }
                        .thenByDescending { if (it.isOutlier) -1.0 else maxOf(it.estimatedMah, it.measuredMah) },
                )
            }
            UsageDashboardFeed(
                dailyScreenUsage = daily,
                apps = sortedApps,
                hasUsagePermission = usageRepository.hasUsageAccessPermission(),
            )
        }
    }
}
