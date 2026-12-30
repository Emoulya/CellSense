package com.cellsense.core.telemetry.engine

import android.os.SystemClock
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.TelemetrySample
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Batches high-frequency telemetry samples in memory and flushes periodically to Room
 * to avoid waking flash storage every second.
 */
@Singleton
class TelemetryWriteBuffer internal constructor(
    private val telemetryRepository: BatteryTelemetryRepository,
    private val monotonicClockMs: () -> Long,
    private val wallClockMs: () -> Long,
) {
    @Inject
    constructor(
        telemetryRepository: BatteryTelemetryRepository,
    ) : this(
        telemetryRepository = telemetryRepository,
        monotonicClockMs = { SystemClock.elapsedRealtime() },
        wallClockMs = { System.currentTimeMillis() },
    )

    private val mutex = Mutex()
    private val buffer = ArrayList<TelemetrySample>(MAX_BUFFER_SIZE)
    private var lastSampleClockMs = 0L
    private var lastFlushClockMs = 0L
    private var lastClockWasMonotonic = false

    suspend fun append(
        snapshot: BatterySnapshot,
        forceFlush: Boolean = false,
    ) {
        val sample = TelemetrySample(
            timestampMs = snapshot.timestampMs,
            levelPercent = snapshot.levelPercent,
            voltageMv = snapshot.voltageMv,
            currentUa = snapshot.normalizedCurrentUa,
            powerMw = snapshot.powerMw,
            tempDeciC = snapshot.tempDeciC,
            status = snapshot.status,
            isScreenOn = snapshot.isScreenOn,
            resolutionTier = 0,
        )
        val useMonotonic = snapshot.elapsedRealtimeMs > 0L
        val clockMs = if (useMonotonic) snapshot.elapsedRealtimeMs else snapshot.timestampMs

        val toPersist: List<TelemetrySample>? = mutex.withLock {
            if (lastClockWasMonotonic != useMonotonic) {
                lastSampleClockMs = 0L
                lastFlushClockMs = 0L
                lastClockWasMonotonic = useMonotonic
            }

            val last = buffer.lastOrNull()
            val sampleDeltaMs = clockMs - lastSampleClockMs
            // Deduplicate sub-4s idle duplicates unless state changed
            if (last == null ||
                lastSampleClockMs == 0L ||
                sampleDeltaMs >= MIN_RECORD_INTERVAL_MS ||
                sampleDeltaMs < 0L ||
                last.levelPercent != sample.levelPercent ||
                last.status != sample.status ||
                last.isScreenOn != sample.isScreenOn
            ) {
                buffer.add(sample)
                lastSampleClockMs = clockMs
            }

            val flushDeltaMs = clockMs - lastFlushClockMs
            val shouldFlush = forceFlush ||
                buffer.size >= MAX_BUFFER_SIZE ||
                (buffer.isNotEmpty() && (lastFlushClockMs == 0L || flushDeltaMs >= FLUSH_INTERVAL_MS || flushDeltaMs < 0L))

            if (shouldFlush) {
                val copy = buffer.toList()
                buffer.clear()
                lastFlushClockMs = clockMs
                copy
            } else {
                null
            }
        }

        if (!toPersist.isNullOrEmpty()) {
            persistWithRetryBuffer(toPersist)
        }
    }

    suspend fun flush() {
        val toPersist = mutex.withLock {
            if (buffer.isEmpty()) return@withLock emptyList()
            val copy = buffer.toList()
            buffer.clear()
            lastFlushClockMs = if (lastClockWasMonotonic) monotonicClockMs() else wallClockMs()
            copy
        }
        if (toPersist.isNotEmpty()) {
            persistWithRetryBuffer(toPersist)
        }
    }

    private suspend fun persistWithRetryBuffer(batch: List<TelemetrySample>) {
        try {
            telemetryRepository.persistSamples(batch)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            mutex.withLock {
                buffer.addAll(0, batch)
                while (buffer.size > MAX_RETRY_BUFFER_SIZE) {
                    buffer.removeAt(0)
                }
            }
            throw e
        }
    }

    companion object {
        private const val MIN_RECORD_INTERVAL_MS = 4_000L
        private const val MAX_BUFFER_SIZE = 12
        private const val MAX_RETRY_BUFFER_SIZE = 600
        private const val FLUSH_INTERVAL_MS = 30_000L
    }
}
