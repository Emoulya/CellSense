package com.cellsense.core.data.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.cellsense.core.common.di.IoDispatcher
import com.cellsense.core.database.dao.SessionDao
import com.cellsense.core.database.dao.TelemetryDao
import com.cellsense.core.database.dao.UsageDao
import com.cellsense.core.database.entity.TelemetrySampleEntity
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Compresses raw high-frequency telemetry samples (>24h) into 1-minute buckets (tier 1),
 * compresses 1-minute buckets (>7d) into 15-minute buckets (tier 2),
 * and prunes samples/sessions older than 31 days to keep database size compact.
 */
@HiltWorker
class DataRetentionWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val telemetryDao: TelemetryDao,
    private val sessionDao: SessionDao,
    private val usageDao: UsageDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(ioDispatcher) {
        val now = System.currentTimeMillis()
        val oneDayAgo = now - 86_400_000L
        val sevenDaysAgo = now - 7 * 86_400_000L
        val thirtyOneDaysAgo = now - 31 * 86_400_000L

        downsampleTier(
            fetch = { telemetryDao.getRawSamplesOlderThan(oneDayAgo) },
            bucketSizeMs = 60_000L,
            targetTier = 1,
        )
        downsampleTier(
            fetch = { telemetryDao.getTier1SamplesOlderThan(sevenDaysAgo) },
            bucketSizeMs = 900_000L,
            targetTier = 2,
        )

        telemetryDao.deleteOlderThan(thirtyOneDaysAgo)
        sessionDao.deleteOldChargingSessions(thirtyOneDaysAgo)
        sessionDao.deleteOldDischargeSessions(thirtyOneDaysAgo)

        val cutoffDay = LocalDate.now().toEpochDay() - 31L
        usageDao.deleteOldDailyUsage(cutoffDay)
        usageDao.deleteOldAppDrain(cutoffDay)

        Result.success()
    }

    private suspend fun downsampleTier(
        fetch: suspend () -> List<TelemetrySampleEntity>,
        bucketSizeMs: Long,
        targetTier: Int,
    ) {
        while (true) {
            val batch = fetch()
            if (batch.isEmpty()) break

            val compacted = batch
                .groupBy { it.timestampMs / bucketSizeMs }
                .map { (_, group) ->
                    val mid = group[group.size / 2]
                    TelemetrySampleEntity(
                        timestampMs = group.map { it.timestampMs }.average().toLong(),
                        levelPercent = group.map { it.levelPercent }.average().roundToInt(),
                        voltageMv = group.map { it.voltageMv }.average().roundToInt(),
                        currentUa = group.map { it.currentUa }.average().toLong(),
                        powerMw = group.map { it.powerMw }.average().roundToInt(),
                        tempDeciC = group.map { it.tempDeciC }.average().roundToInt(),
                        statusName = mid.statusName,
                        isScreenOn = group.count { it.isScreenOn } >= (group.size / 2.0),
                        resolutionTier = targetTier,
                    )
                }

            telemetryDao.replaceSamples(
                newRows = compacted,
                oldIds = batch.map { it.id },
            )
        }
    }

    companion object {
        private const val WORK_NAME = "cellsense_data_retention"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<DataRetentionWorker>(12, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }
    }
}
