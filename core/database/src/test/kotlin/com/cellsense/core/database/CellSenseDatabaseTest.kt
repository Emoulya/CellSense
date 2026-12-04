package com.cellsense.core.database

import android.content.Context
import androidx.room.Room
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
}
