package com.cellsense.core.data.worker

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import com.cellsense.core.database.CellSenseDatabase
import com.cellsense.core.database.entity.AppDrainDailyEntity
import com.cellsense.core.database.entity.ChargingSessionEntity
import com.cellsense.core.database.entity.DailyScreenUsageEntity
import com.cellsense.core.database.entity.DischargeSessionEntity
import com.cellsense.core.database.entity.TelemetrySampleEntity
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DataRetentionWorkerTest {

    private lateinit var context: Context
    private lateinit var db: CellSenseDatabase

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, CellSenseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `compacts 6000 raw rows older than 2 days atomically, prunes 31d+ rows, and is idempotent`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val now = System.currentTimeMillis()
        val twoDaysAgoStart = now - 2 * 86_400_000L
        val thirtyFiveDaysAgo = now - 35 * 86_400_000L
        val oldEpochDay = LocalDate.now().toEpochDay() - 35L
        val recentEpochDay = LocalDate.now().toEpochDay()

        // 6,000 raw tier-0 samples spaced 1s apart (~100 minutes) older than 24h (> 999 SQLite limit!)
        val rawSamples = (0 until 6_000).map { i ->
            TelemetrySampleEntity(
                timestampMs = twoDaysAgoStart + i * 1_000L,
                levelPercent = 70,
                voltageMv = 3_950,
                currentUa = -500_000L,
                powerMw = -1_975,
                tempDeciC = 320,
                statusName = "DISCHARGING",
                isScreenOn = true,
                resolutionTier = 0,
            )
        }
        val todaySample = TelemetrySampleEntity(
            timestampMs = now - 60_000L,
            levelPercent = 65,
            voltageMv = 3_920,
            currentUa = -450_000L,
            powerMw = -1_764,
            tempDeciC = 315,
            statusName = "DISCHARGING",
            isScreenOn = true,
            resolutionTier = 0,
        )
        db.telemetryDao().insertSamples(rawSamples.chunked(1_000).flatten() + todaySample)

        db.sessionDao().insertChargingSession(
            ChargingSessionEntity(
                startTimeMs = thirtyFiveDaysAgo - 3_600_000L,
                endTimeMs = thirtyFiveDaysAgo,
                startLevelPct = 20,
                endLevelPct = 90,
                startChargeCounterUah = 1_000_000L,
                endChargeCounterUah = 4_500_000L,
                integratedMah = 3_500.0,
                avgPowerWatts = 18.0,
                peakPowerWatts = 22.0,
                peakPowerLevelPct = 35,
                maxTempC = 38.0,
                peakTempLevelPct = 45,
                pluggedTypeName = "AC",
                isValidForHealth = true,
                isOngoing = false,
            ),
        )
        db.sessionDao().insertDischargeSession(
            DischargeSessionEntity(
                startTimeMs = thirtyFiveDaysAgo - 7_200_000L,
                endTimeMs = thirtyFiveDaysAgo,
                startLevelPct = 90,
                endLevelPct = 50,
                usedMah = 2_000.0,
                avgTempC = 33.0,
                maxTempC = 36.0,
                screenOnDurationMs = 3_600_000L,
                screenOnUsedMah = 1_500.0,
                screenOnDropPct = 30,
                screenOffDurationMs = 3_600_000L,
                screenOffUsedMah = 500.0,
                screenOffDropPct = 10,
                isOngoing = false,
            ),
        )
        db.usageDao().upsertDailyScreenUsage(DailyScreenUsageEntity(oldEpochDay, 3_600_000L, 3_600_000L, 400.0))
        db.usageDao().upsertDailyScreenUsage(DailyScreenUsageEntity(recentEpochDay, 1_800_000L, 1_800_000L, 200.0))
        db.usageDao().upsertAppDrain(
            listOf(
                AppDrainDailyEntity(oldEpochDay, "com.old", "Old", 1_000_000L, 100.0, false),
                AppDrainDailyEntity(recentEpochDay, "com.recent", "Recent", 1_000_000L, 100.0, false),
            ),
        )

        val workerFactory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): ListenableWorker = DataRetentionWorker(
                appContext = appContext,
                workerParams = workerParameters,
                telemetryDao = db.telemetryDao(),
                sessionDao = db.sessionDao(),
                usageDao = db.usageDao(),
                ioDispatcher = dispatcher,
            )
        }

        val worker = TestListenableWorkerBuilder<DataRetentionWorker>(context)
            .setWorkerFactory(workerFactory)
            .build()

        val firstResult = worker.doWork()
        assertEquals(ListenableWorker.Result.success(), firstResult)

        // All 6,000 old raw rows removed; compacted to ~100 1m buckets + 1 recent raw sample
        assertEquals(0, db.telemetryDao().getRawSamplesOlderThan(now - 86_400_000L).size)
        val countAfterFirst = db.telemetryDao().countAll()
        assertTrue("Expected ~101 samples after compaction, got $countAfterFirst", countAfterFirst in 95..105)

        // >31d sessions & usage pruned while recent day kept
        assertEquals(0, db.sessionDao().getClosedChargingSessions().size)
        assertEquals(null, db.usageDao().getDailyScreenUsage(oldEpochDay))
        assertEquals(0, db.usageDao().getAppDrainForDay(oldEpochDay).size)
        assertEquals(1_800_000L, db.usageDao().getDailyScreenUsage(recentEpochDay)?.screenOnMs)

        // Idempotent second run changes nothing
        val worker2 = TestListenableWorkerBuilder<DataRetentionWorker>(context)
            .setWorkerFactory(workerFactory)
            .build()
        assertEquals(ListenableWorker.Result.success(), worker2.doWork())
        assertEquals(countAfterFirst, db.telemetryDao().countAll())
    }
}
