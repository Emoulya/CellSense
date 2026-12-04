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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlin.math.abs
import javax.inject.Inject
import javax.inject.Singleton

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

    override val liveSnapshot: Flow<BatterySnapshot> = hardwareSource
        .observeLiveSnapshots(samplingIntervalMs)
        .onEach { snap -> appendToRingBuffer(snap) }
        .shareIn(
            scope = applicationScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
            replay = 1,
        )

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

    override fun observeSamples(timeRange: TimeRange): Flow<List<TelemetrySample>> {
        val initialSinceMs = System.currentTimeMillis() - timeRange.durationMs
        return combine(
            telemetryDao.observeSamplesSince(sinceMs = initialSinceMs, maxTier = 1),
            liveRingBuffer,
        ) { dbEntities, ringSamples ->
            val cutoff = System.currentTimeMillis() - timeRange.durationMs
            val dbDomain = dbEntities.map { it.toDomain() }.filter { it.timestampMs >= cutoff }
            val recentRing = ringSamples.filter { it.timestampMs >= cutoff }

            val merged = (dbDomain + recentRing)
                .sortedBy { it.timestampMs }
                .distinctBy { it.timestampMs / 1_000L }

            LttbDownsampler.downsample(
                items = merged,
                threshold = 180,
                xSelector = { it.timestampMs.toDouble() },
                ySelector = { abs(it.powerMw).toDouble() + it.voltageMv.toDouble() + it.tempDeciC * 10.0 },
            )
        }.flowOn(defaultDispatcher)
    }

    override fun observeHistorySamples(historyRange: HistoryRange): Flow<List<TelemetrySample>> {
        val windowMs = historyRange.days * 86_400_000L
        val sinceMs = System.currentTimeMillis() - windowMs
        return combine(
            telemetryDao.observeSamplesSince(sinceMs = sinceMs, maxTier = 2),
            liveRingBuffer,
        ) { entities, ringSamples ->
            val cutoff = System.currentTimeMillis() - windowMs
            val dbDomain = entities.map { it.toDomain() }.filter { it.timestampMs >= cutoff }
            val recentRing = ringSamples.filter { it.timestampMs >= cutoff }
            val merged = (dbDomain + recentRing)
                .sortedBy { it.timestampMs }
                .distinctBy { it.timestampMs / 1_000L }

            LttbDownsampler.downsample(
                items = merged,
                threshold = 220,
                xSelector = { it.timestampMs.toDouble() },
                ySelector = { it.levelPercent * 100.0 + abs(it.powerMw) * 0.05 + it.tempDeciC * 10.0 },
            )
        }.flowOn(defaultDispatcher)
    }

    override fun observeSamplesBetween(startMs: Long, endMs: Long): Flow<List<TelemetrySample>> =
        combine(
            telemetryDao.observeSamplesInRange(startMs, endMs),
            liveRingBuffer,
        ) { entities, ringSamples ->
            val dbDomain = entities.map { it.toDomain() }
            val ringInRange = ringSamples.filter { it.timestampMs in startMs..endMs }
            val merged = (dbDomain + ringInRange)
                .sortedBy { it.timestampMs }
                .distinctBy { it.timestampMs / 1_000L }

            LttbDownsampler.downsample(
                items = merged,
                threshold = 180,
                xSelector = { it.timestampMs.toDouble() },
                ySelector = { it.levelPercent * 100.0 + it.tempDeciC * 10.0 },
            )
        }.flowOn(defaultDispatcher)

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
    }
}
