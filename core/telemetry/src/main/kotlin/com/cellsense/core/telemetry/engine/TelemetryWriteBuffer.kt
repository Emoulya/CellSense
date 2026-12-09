package com.cellsense.core.telemetry.engine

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
class TelemetryWriteBuffer @Inject constructor(
    private val telemetryRepository: BatteryTelemetryRepository,
) {
    private val mutex = Mutex()
    private val buffer = ArrayList<TelemetrySample>(MAX_BUFFER_SIZE)
    private var lastFlushTimeMs = 0L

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

        val toPersist: List<TelemetrySample>? = mutex.withLock {
            val last = buffer.lastOrNull()
            // Deduplicate sub-3s idle duplicates unless state changed
            if (last == null ||
                (snapshot.timestampMs - last.timestampMs) >= MIN_RECORD_INTERVAL_MS ||
                last.levelPercent != sample.levelPercent ||
                last.status != sample.status ||
                last.isScreenOn != sample.isScreenOn
            ) {
                buffer.add(sample)
            }

            val shouldFlush = forceFlush ||
                buffer.size >= MAX_BUFFER_SIZE ||
                (buffer.isNotEmpty() && (snapshot.timestampMs - lastFlushTimeMs) >= FLUSH_INTERVAL_MS)

            if (shouldFlush) {
                val copy = buffer.toList()
                buffer.clear()
                lastFlushTimeMs = snapshot.timestampMs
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
            lastFlushTimeMs = System.currentTimeMillis()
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
