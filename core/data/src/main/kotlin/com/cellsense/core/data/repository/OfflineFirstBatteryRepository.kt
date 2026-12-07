package com.cellsense.core.data.repository

import com.cellsense.core.common.di.ApplicationScope
import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.common.di.IoDispatcher
import com.cellsense.core.common.math.LttbDownsampler
import com.cellsense.core.data.mapper.toDomain
import com.cellsense.core.data.mapper.toEntity
import com.cellsense.core.database.dao.TelemetryDao
import com.cellsense.core.domain.repository.BatteryHardwareSource
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.HistoryRange
import com.cellsense.core.model.MetricStatistics
import com.cellsense.core.model.TelemetrySample
import com.cellsense.core.model.TimeRange
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

@Singleton
class OfflineFirstBatteryRepository @Inject constructor(
    private val hardwareSource: BatteryHardwareSource,
    private val telemetryDao: TelemetryDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    @ApplicationScope applicationScope: CoroutineScope,
) : BatteryTelemetryRepository {

    private val samplingIntervalMs = MutableStateFlow(1_000L)
    private val liveRingBuffer = MutableStateFlow<List<TelemetrySample>>(emptyList())

    @Volatile
    private var _currentSnapshot: BatterySnapshot? = null

    override val currentSnapshot: BatterySnapshot?
        get() = _currentSnapshot

    override val liveSnapshot: Flow<BatterySnapshot> = hardwareSource
        .observeLiveSnapshots(samplingIntervalMs)
        .onEach { snap ->
            _currentSnapshot = snap
            appendToRingBuffer(snap)
        }
        .shareIn(
            scope = applicationScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
            replay = 1,
        )

    override fun getRecentRingSamples(timeRange: TimeRange): List<TelemetrySample> {
        val cutoff = System.currentTimeMillis() - timeRange.durationMs
        return liveRingBuffer.value.filter { it.timestampMs >= cutoff }
    }

    private fun appendToRingBuffer(snap: BatterySnapshot) {
        val sample = TelemetrySample(
            timestampMs = snap.timestampMs,
            levelPercent = snap.levelPercent,
            voltageMv = snap.voltageMv,
            currentUa = snap.normalizedCurrentUa,
            powerMw = snap.powerMw,
            tempDeciC = snap.tempDeciC,
            status = snap.status,
            isScreenOn = snap.isScreenOn,
            resolutionTier = 0,
        )
        liveRingBuffer.update { current ->
            val last = current.lastOrNull()
            if (last != null && (sample.timestampMs - last.timestampMs) < 900L && last.status == sample.status) {
                current.dropLast(1) + sample
            } else {
                (current + sample).takeLast(MAX_LIVE_RING_SAMPLES)
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeSamples(timeRange: TimeRange): Flow<List<TelemetrySample>> {
        val ringFlow = when (timeRange) {
            TimeRange.ONE_MIN, TimeRange.TEN_MIN -> liveRingBuffer
            TimeRange.ONE_HOUR, TimeRange.SIX_HOURS -> liveRingBuffer.throttleLatest(COARSE_RING_THROTTLE_MS)
        }
        return tickerFlow(periodMs = LIVE_WINDOW_REFRESH_MS)
            .flatMapLatest {
                val initialSinceMs = System.currentTimeMillis() - timeRange.durationMs
                val dbFlow = telemetryDao.observeSamplesSince(sinceMs = initialSinceMs, maxTier = 1)
                    .map { entities -> entities.map { it.toDomain() } }
                combine(dbFlow, ringFlow) { dbDomain, ringSamples ->
                    val cutoff = System.currentTimeMillis() - timeRange.durationMs
                    mergeAndDownsample(
                        dbSamples = dbDomain.filter { it.timestampMs >= cutoff },
                        ringSamples = ringSamples.filter { it.timestampMs >= cutoff },
                        threshold = 180,
                        ySelector = { abs(it.powerMw).toDouble() + it.voltageMv.toDouble() + it.tempDeciC * 10.0 },
                    )
                }
            }
            .flowOn(defaultDispatcher)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeHistorySamples(historyRange: HistoryRange): Flow<List<TelemetrySample>> {
        val windowMs = historyRange.days * 86_400_000L
        return tickerFlow(periodMs = HISTORY_WINDOW_REFRESH_MS)
            .flatMapLatest {
                val sinceMs = System.currentTimeMillis() - windowMs
                telemetryDao.observeSamplesSince(sinceMs = sinceMs, maxTier = 2)
                    .map { entities ->
                        val cutoff = System.currentTimeMillis() - windowMs
                        val filtered = entities
                            .asSequence()
                            .map { it.toDomain() }
                            .filter { it.timestampMs >= cutoff }
                            .sortedBy { it.timestampMs }
                            .toList()
                        LttbDownsampler.downsample(
                            items = filtered,
                            threshold = 220,
                            xSelector = { it.timestampMs.toDouble() },
                            ySelector = { it.levelPercent * 100.0 + abs(it.powerMw) * 0.05 + it.tempDeciC * 10.0 },
                        )
                    }
            }
            .flowOn(defaultDispatcher)
    }

    private fun <T> Flow<T>.throttleLatest(periodMs: Long): Flow<T> =
        conflate().transform { value ->
            emit(value)
            delay(periodMs)
        }

    override fun observeSamplesBetween(startMs: Long, endMs: Long): Flow<List<TelemetrySample>> {
        val dbFlow = telemetryDao.observeSamplesInRange(startMs, endMs)
            .map { entities -> entities.map { it.toDomain() } }
        return combine(dbFlow, liveRingBuffer) { dbDomain, ringSamples ->
            mergeAndDownsample(
                dbSamples = dbDomain,
                ringSamples = ringSamples.filter { it.timestampMs in startMs..endMs },
                threshold = 180,
                ySelector = { it.levelPercent * 100.0 + it.tempDeciC * 10.0 },
            )
        }.flowOn(defaultDispatcher)
    }

    private fun mergeAndDownsample(
        dbSamples: List<TelemetrySample>,
        ringSamples: List<TelemetrySample>,
        threshold: Int,
        ySelector: (TelemetrySample) -> Double,
    ): List<TelemetrySample> {
        val merged = (dbSamples + ringSamples)
            .sortedBy { it.timestampMs }
            .distinctBy { it.timestampMs / 1_000L }

        return LttbDownsampler.downsample(
            items = merged,
            threshold = threshold,
            xSelector = { it.timestampMs.toDouble() },
            ySelector = ySelector,
        )
    }

    private fun tickerFlow(periodMs: Long): Flow<Unit> = flow {
        emit(Unit)
        while (true) {
            delay(periodMs)
            emit(Unit)
        }
    }

    override suspend fun persistSamples(samples: List<TelemetrySample>) {
        if (samples.isEmpty()) return
        withContext(ioDispatcher) {
            telemetryDao.insertSamples(samples.map { it.toEntity() })
        }
    }

    override suspend fun computeStatistics(
        samples: List<TelemetrySample>,
        valueSelector: (TelemetrySample) -> Double,
    ): MetricStatistics = withContext(defaultDispatcher) {
        if (samples.isEmpty()) {
            return@withContext MetricStatistics(0.0, 0.0, 0.0, 0)
        }
        var sum = 0.0
        var minVal = Double.POSITIVE_INFINITY
        var maxVal = Double.NEGATIVE_INFINITY
        samples.forEach { sample ->
            val v = valueSelector(sample)
            sum += v
            if (v < minVal) minVal = v
            if (v > maxVal) maxVal = v
        }
        MetricStatistics(
            average = sum / samples.size,
            minimum = minVal,
            maximum = maxVal,
            sampleCount = samples.size,
        )
    }

    companion object {
        private const val MAX_LIVE_RING_SAMPLES = 240
        private const val COARSE_RING_THROTTLE_MS = 15_000L
        private const val LIVE_WINDOW_REFRESH_MS = 60_000L
        private const val HISTORY_WINDOW_REFRESH_MS = 300_000L
    }
}
