package com.cellsense.core.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.cellsense.core.database.dao.SessionDao
import com.cellsense.core.database.dao.TelemetryDao
import com.cellsense.core.database.entity.ChargingSessionEntity
import com.cellsense.core.database.entity.TelemetrySampleEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class CellSenseDatabaseTest {

    private lateinit var db: CellSenseDatabase
    private lateinit var telemetryDao: TelemetryDao
    private lateinit var sessionDao: SessionDao

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, CellSenseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        telemetryDao = db.telemetryDao()
        sessionDao = db.sessionDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `telemetryDao inserts and filters samples by timestamp and tier`() = runTest {
        val samples = listOf(
            TelemetrySampleEntity(0, 1_000L, 50, 3_900, -500_000L, -1_950, 310, "DISCHARGING", true, 0),
            TelemetrySampleEntity(0, 5_000L, 51, 4_150, 2_100_000L, 8_715, 330, "CHARGING", true, 0),
            TelemetrySampleEntity(0, 10_000L, 52, 4_180, 2_350_000L, 9_823, 346, "CHARGING", true, 1),
        )
        telemetryDao.insertSamples(samples)

        telemetryDao.observeSamplesSince(sinceMs = 4_000L, maxTier = 1).test {
            val result = awaitItem()
            assertEquals(2, result.size)
            assertEquals(5_000L, result[0].timestampMs)
            assertEquals(10_000L, result[1].timestampMs)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `sessionDao tracks ongoing and completed charging sessions`() = runTest {
        val id = sessionDao.insertChargingSession(
            ChargingSessionEntity(
                startTimeMs = 1_000L,
                endTimeMs = 1_000L,
                startLevelPct = 32,
                endLevelPct = 32,
                startChargeCounterUah = 1_450_000L,
                endChargeCounterUah = 1_450_000L,
                integratedMah = 0.0,
                avgPowerWatts = 11.2,
                peakPowerWatts = 18.2,
                peakPowerLevelPct = 35,
                maxTempC = 38.4,
                peakTempLevelPct = 35,
                pluggedTypeName = "AC",
                isValidForHealth = false,
                isOngoing = true,
            ),
        )

        val ongoing = sessionDao.getOngoingChargingSession()
        assertNotNull(ongoing)
        assertEquals(id, ongoing?.id)
    }

    @Test
    fun `replaceSamples handles more than 999 old ids atomically without SQL variable overflow`() = runTest {
        val rawSamples = (1..1_500).map { i ->
            TelemetrySampleEntity(
                timestampMs = i * 1_000L,
                levelPercent = 60,
                voltageMv = 3_900,
                currentUa = -500_000L,
                powerMw = -1_950,
                tempDeciC = 320,
                statusName = "DISCHARGING",
                isScreenOn = true,
                resolutionTier = 0,
            )
        }
        telemetryDao.insertSamples(rawSamples)
        val fetched = telemetryDao.getRawSamplesOlderThan(olderThanMs = 2_000_000L, limit = 5_000)
        assertEquals(1_500, fetched.size)

        val compacted = listOf(
            TelemetrySampleEntity(
                timestampMs = 60_000L,
                levelPercent = 60,
                voltageMv = 3_900,
                currentUa = -500_000L,
                powerMw = -1_950,
                tempDeciC = 320,
                statusName = "DISCHARGING",
                isScreenOn = true,
                resolutionTier = 1,
            ),
        )
        telemetryDao.replaceSamples(
            newRows = compacted,
            oldIds = fetched.map { it.id },
        )

        assertEquals(1, telemetryDao.countAll())
        assertEquals(0, telemetryDao.getRawSamplesOlderThan(olderThanMs = 2_000_000L).size)
    }

    @Test
    fun `replaceSamples deletes 40000 old ids across 900-id chunks above modern SQLite limit`() = runTest {
        val total = 40_000
        (0 until total step 1_000).forEach { start ->
            val batch = (start until minOf(start + 1_000, total)).map { i ->
                TelemetrySampleEntity(
                    timestampMs = i * 1_000L,
                    levelPercent = 60,
                    voltageMv = 3_900,
                    currentUa = -500_000L,
                    powerMw = -1_950,
                    tempDeciC = 320,
                    statusName = "DISCHARGING",
                    isScreenOn = true,
                    resolutionTier = 0,
                )
            }
            telemetryDao.insertSamples(batch)
        }
        assertEquals(total, telemetryDao.countAll())

        val allIds = telemetryDao.getRawSamplesOlderThan(olderThanMs = Long.MAX_VALUE, limit = 50_000).map { it.id }
        assertEquals(total, allIds.size)

        telemetryDao.replaceSamples(
            newRows = emptyList(),
            oldIds = allIds,
        )
        assertEquals(0, telemetryDao.countAll())
    }

    @Test
    fun `migration 1 to 2 preserves existing usage rows and applies default v2 columns`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test.db"
        context.deleteDatabase(dbName)

        // Create authentic v1 schema and seed historical data
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `daily_screen_usage` (`epochDay` INTEGER NOT NULL, `screenOnMs` INTEGER NOT NULL, `screenOffMs` INTEGER NOT NULL, `totalDrainMah` REAL NOT NULL, PRIMARY KEY(`epochDay`))",
                        )
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `app_drain_daily` (`epochDay` INTEGER NOT NULL, `packageName` TEXT NOT NULL, `appLabel` TEXT NOT NULL, `foregroundMs` INTEGER NOT NULL, `measuredMah` REAL NOT NULL, `isSystemOrBackground` INTEGER NOT NULL, PRIMARY KEY(`epochDay`, `packageName`))",
                        )
                        db.execSQL(
                            "CREATE INDEX IF NOT EXISTS `index_app_drain_daily_epochDay` ON `app_drain_daily` (`epochDay`)",
                        )
                        db.execSQL("INSERT INTO daily_screen_usage VALUES (20400, 1800000, 3600000, 420.5)")
                        db.execSQL("INSERT INTO app_drain_daily VALUES (20400, 'com.example.app', 'Example', 1800000, 210.0, 0)")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        helper.writableDatabase.close()
        helper.close()

        // Verify MIGRATION_1_2 executes directly on v1 DB and exposes defaults
        val helperV2 = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
                        CellSenseDatabase.MIGRATION_1_2.migrate(db)
                    }
                })
                .build(),
        )
        val migratedDb = helperV2.writableDatabase
        migratedDb.query("SELECT screenOnMs, screenOnSource, monitoredMs FROM daily_screen_usage WHERE epochDay = 20400").use { c ->
            assertEquals(true, c.moveToFirst())
            assertEquals(1_800_000L, c.getLong(0))
            assertEquals(0, c.getInt(1))
            assertEquals(0L, c.getLong(2))
        }
        migratedDb.query("SELECT foregroundMs, measuredForegroundMs, launchCount, lastUsedMs, attributionVersion FROM app_drain_daily WHERE packageName = 'com.example.app'").use { c ->
            assertEquals(true, c.moveToFirst())
            assertEquals(1_800_000L, c.getLong(0))
            assertEquals(0L, c.getLong(1))
            assertEquals(0, c.getInt(2))
            assertEquals(true, c.isNull(3))
            assertEquals(1, c.getInt(4))
        }
        migratedDb.close()
        helperV2.close()
        context.deleteDatabase(dbName)
    }
}
