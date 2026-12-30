package com.cellsense.core.data.repository

import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.common.di.IoDispatcher
import com.cellsense.core.common.math.CoulombHealthCalculator
import com.cellsense.core.common.math.SessionEnergyCalculator
import com.cellsense.core.data.mapper.toDomain
import com.cellsense.core.data.mapper.toEntity
import com.cellsense.core.database.dao.SessionDao
import com.cellsense.core.datastore.PreferencesDataSource
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.domain.repository.SessionRepository
import com.cellsense.core.domain.repository.WidgetRefreshReason
import com.cellsense.core.domain.repository.WidgetRefresher
import com.cellsense.core.model.ChargingSession
import com.cellsense.core.model.DischargeSession
import com.cellsense.core.model.HealthMeasurement
import com.cellsense.core.model.HealthSummary
import com.cellsense.core.model.HistoryRange
import com.cellsense.core.model.ThermalCondition
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DefaultSessionRepository internal constructor(
    private val sessionDao: SessionDao,
    private val preferencesDataSource: PreferencesDataSource,
    private val telemetryRepository: BatteryTelemetryRepository,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    private val widgetRefresher: WidgetRefresher = WidgetRefresher.NoOp,
) : SessionRepository {

    @Inject
    constructor(
        sessionDao: SessionDao,
        preferencesDataSource: PreferencesDataSource,
        telemetryRepository: BatteryTelemetryRepository,
        widgetRefresher: WidgetRefresher,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
        @DefaultDispatcher defaultDispatcher: CoroutineDispatcher,
    ) : this(
        sessionDao,
        preferencesDataSource,
        telemetryRepository,
        ioDispatcher,
        defaultDispatcher,
        widgetRefresher,
    )

    private val _chargeHistoryEpoch = MutableStateFlow(0L)
    override val chargeHistoryEpoch: Flow<Long> = _chargeHistoryEpoch.asStateFlow()
    private val cycleSeedMutex = Mutex()
    @Volatile
    private var cycleSeedDone = false

    override fun observeLatestChargingSession(): Flow<ChargingSession?> =
        sessionDao.observeLatestChargingSession().map { it?.toDomain() }

    override fun observeChargingSessions(historyRange: HistoryRange): Flow<List<ChargingSession>> {
        val sinceMs = System.currentTimeMillis() - historyRange.days * 86_400_000L
        return sessionDao.observeChargingSessionsSince(sinceMs)
            .map { list -> list.map { it.toDomain() } }
    }

    override fun observeChargingSessionCount(): Flow<Int> =
        sessionDao.observeChargingSessionCount()

    override fun observeLatestDischargeSession(): Flow<DischargeSession?> =
        sessionDao.observeLatestDischargeSession().map { it?.toDomain() }

    override fun observeDischargeSession(sessionId: Long?): Flow<DischargeSession?> =
        if (sessionId != null) {
            sessionDao.observeDischargeSessionById(sessionId).map { it?.toDomain() }
        } else {
            sessionDao.observeLatestDischargeSession().map { it?.toDomain() }
        }

    override fun observeRecentCompletedDischarges(): Flow<List<DischargeSession>> =
        sessionDao.observeRecentCompletedDischargeSessions().map { list -> list.map { it.toDomain() } }

    override fun observeHealthSummary(): Flow<HealthSummary> = combine(
        sessionDao.observeHealthMeasurements(),
        sessionDao.observeLatestChargingSession(),
        preferencesDataSource.accumulatedChargedMah,
        preferencesDataSource.userPreferences,
        telemetryRepository.liveSnapshot,
    ) { measurementEntities, latestCharging, accumulatedClosedMah, prefs, snapshot ->
        val rawMeasurements = measurementEntities.map { it.toDomain() }
        val designCap = prefs.calibration.resolvedDesignCapacityMah
        val measurements = if (designCap != null) {
            rawMeasurements.map { m ->
                if (m.designCapMah <= 0) {
                    m.copy(
                        designCapMah = designCap,
                        healthPercent = ((m.measuredCapMah.toDouble() / designCap) * 100.0)
                            .roundToInt()
                            .coerceIn(1, 110),
                    )
                } else {
                    m
                }
            }
        } else {
            rawMeasurements
        }
        val aggregation = CoulombHealthCalculator.aggregateHealth(
            measurements = measurements,
            designCapacityMah = designCap,
            instantChargeCounterUah = snapshot.chargeCounterUah,
            currentLevelPct = snapshot.levelPercent,
        )

        val validCount = measurements.count { it.deltaSocPct >= CoulombHealthCalculator.MIN_VALID_DELTA_SOC }
        val lastMeasurement = measurements.lastOrNull()
        val ongoingMah = if (latestCharging?.isOngoing == true) {
            sessionChargedMah(
                integratedMah = latestCharging.integratedMah,
                startChargeCounterUah = latestCharging.startChargeCounterUah,
                endChargeCounterUah = latestCharging.endChargeCounterUah,
            )
        } else {
            0.0
        }
        val totalChargedMah = accumulatedClosedMah + ongoingMah
        val localAccumulatedCycles = if (designCap != null && designCap > 0) {
            (totalChargedMah / designCap).roundToInt()
        } else {
            0
        }

        val cycleCount = snapshot.hardwareCycleCount?.takeIf { it >= 0 } ?: localAccumulatedCycles

        HealthSummary(
            estimatedCapacityMah = aggregation.estimatedCapacityMah,
            designCapacityMah = designCap,
            healthPercent = aggregation.healthPercent,
            tier = CoulombHealthCalculator.classifyHealthTier(aggregation.healthPercent, validCount),
            chargeCycles = cycleCount,
            measuredAtPct = lastMeasurement?.measuredAtPct ?: snapshot.levelPercent,
            lastMeasuredTimeMs = lastMeasurement?.timestampMs,
            validSessionCount = validCount,
            reportedCondition = snapshot.healthCondition,
            historyTrend = measurements,
        )
    }
        .onStart { ensureCycleAccumulatorSeeded() }
        .flowOn(defaultDispatcher)

    override suspend fun getOngoingChargingSession(): ChargingSession? = withContext(ioDispatcher) {
        sessionDao.getOngoingChargingSession()?.toDomain()
    }

    override suspend fun saveChargingSession(session: ChargingSession): Long = withContext(ioDispatcher) {
        val shouldRecordCycles = if (!session.isOngoing) {
            ensureCycleAccumulatorSeeded()
            if (session.id != 0L) {
                sessionDao.getChargingSessionById(session.id)?.isOngoing == true
            } else {
                true
            }
        } else {
            false
        }

        val entity = session.toEntity()
        val savedId = if (session.id == 0L) {
            sessionDao.insertChargingSession(entity)
        } else {
            sessionDao.updateChargingSession(entity)
            session.id
        }

        if (shouldRecordCycles) {
            val gainedMah = sessionChargedMah(
                integratedMah = session.integratedMah,
                startChargeCounterUah = session.startChargeCounterUah,
                endChargeCounterUah = session.endChargeCounterUah,
            )
            preferencesDataSource.addChargedMah(gainedMah)
        }
        savedId
    }

    private suspend fun ensureCycleAccumulatorSeeded() {
        if (cycleSeedDone) return
        cycleSeedMutex.withLock {
            if (cycleSeedDone) return
            val closedTotalMah = withContext(ioDispatcher) {
                sessionDao.getClosedChargingSessions().sumOf { entity ->
                    sessionChargedMah(
                        integratedMah = entity.integratedMah,
                        startChargeCounterUah = entity.startChargeCounterUah,
                        endChargeCounterUah = entity.endChargeCounterUah,
                    )
                }
            }
            preferencesDataSource.seedAccumulatedChargedMahIfNeeded(closedTotalMah)
            cycleSeedDone = true
        }
    }

    private fun sessionChargedMah(
        integratedMah: Double,
        startChargeCounterUah: Long,
        endChargeCounterUah: Long,
    ): Double = SessionEnergyCalculator.chargedMah(
        startChargeCounterUah = startChargeCounterUah,
        endChargeCounterUah = endChargeCounterUah,
        integratedMahFallback = integratedMah,
    )

    override suspend fun clearChargeHistory() = withContext(ioDispatcher) {
        ensureCycleAccumulatorSeeded()
        sessionDao.clearAllChargingSessions()
        _chargeHistoryEpoch.update { it + 1L }
        widgetRefresher.refreshAll(WidgetRefreshReason.SESSION_CLOSED)
    }

    override suspend fun getOngoingDischargeSession(): DischargeSession? = withContext(ioDispatcher) {
        sessionDao.getOngoingDischargeSession()?.toDomain()
    }

    override suspend fun saveDischargeSession(session: DischargeSession): Long = withContext(ioDispatcher) {
        val entity = session.toEntity()
        if (session.id == 0L) {
            sessionDao.insertDischargeSession(entity)
        } else {
            sessionDao.updateDischargeSession(entity)
            session.id
        }
    }

    override suspend fun saveHealthMeasurement(measurement: HealthMeasurement): Long = withContext(ioDispatcher) {
        if (measurement.sessionId > 0L && sessionDao.countHealthMeasurementsForSession(measurement.sessionId) > 0) {
            return@withContext 0L
        }
        sessionDao.insertHealthMeasurement(measurement.toEntity())
    }

    override suspend fun closeOngoingSessions(endTimeMs: Long): Unit = withContext(ioDispatcher) {
        sessionDao.getOngoingChargingSession()?.toDomain()?.let { ongoing ->
            // Route through saveChargingSession so accumulated cycle mAh is recorded once.
            saveChargingSession(
                ongoing.copy(
                    isOngoing = false,
                    endTimeMs = maxOf(ongoing.endTimeMs, endTimeMs),
                ),
            )
        }
        sessionDao.getOngoingDischargeSession()?.toDomain()?.let { ongoing ->
            saveDischargeSession(
                ongoing.copy(
                    isOngoing = false,
                    endTimeMs = maxOf(ongoing.endTimeMs, endTimeMs),
                ),
            )
        }
    }
}
