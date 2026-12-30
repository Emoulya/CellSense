package com.cellsense.core.data.repository

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.cellsense.core.database.CellSenseDatabase
import com.cellsense.core.datastore.PreferencesDataSource
import com.cellsense.core.domain.repository.BatteryTelemetryRepository
import com.cellsense.core.model.BatterySnapshot
import com.cellsense.core.model.ChargeStatus
import com.cellsense.core.model.ChargingSession
import com.cellsense.core.model.HealthMeasurement
import com.cellsense.core.model.PluggedType
import com.cellsense.core.model.ThermalCondition
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class DefaultSessionRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var db: CellSenseDatabase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, CellSenseDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `charge cycles persist permanently across clearChargeHistory and 31d pruning without double counting`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { tempFolder.newFile("session_cycles.preferences_pb") },
        )
        val prefs = PreferencesDataSource(dataStore)
        prefs.setDetectedDesignCapacity(5_000)

        val liveFlow = MutableStateFlow(
            BatterySnapshot(
                timestampMs = 500_000L,
                levelPercent = 80,
                voltageMv = 4_100,
                rawCurrentUa = 0L,
                normalizedCurrentUa = 0L,
                powerMw = 0,
                tempDeciC = 300,
                chargeCounterUah = 4_000_000L,
                energyCounterNwh = 0L,
                status = ChargeStatus.DISCHARGING,
                pluggedType = PluggedType.NONE,
                healthCondition = ThermalCondition.GOOD,
                technology = "Li-poly",
                hardwareCycleCount = null,
                systemChargeTimeRemainingMs = null,
                isScreenOn = true,
            ),
        )
        val telemetryRepo = mockk<BatteryTelemetryRepository> {
            every { liveSnapshot } returns liveFlow
        }

        val repo = DefaultSessionRepository(
            sessionDao = db.sessionDao(),
            preferencesDataSource = prefs,
            telemetryRepository = telemetryRepo,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
        )

        // Start ongoing charging session (0 mAh initially) and update to 5,000 mAh (1 cycle) before closing
        val id = repo.saveChargingSession(
            ChargingSession(
                startTimeMs = 1_000L,
                endTimeMs = 1_000L,
                startLevelPct = 10,
                endLevelPct = 10,
                startChargeCounterUah = 500_000L,
                endChargeCounterUah = 500_000L,
                integratedMah = 0.0,
                avgPowerWatts = 15.0,
                peakPowerWatts = 18.0,
                peakPowerLevelPct = 20,
                maxTempC = 36.0,
                peakTempLevelPct = 40,
                pluggedType = PluggedType.AC,
                isValidForHealth = false,
                isOngoing = true,
            ),
        )
        repo.saveChargingSession(
            ChargingSession(
                id = id,
                startTimeMs = 1_000L,
                endTimeMs = 100_000L,
                startLevelPct = 10,
                endLevelPct = 100,
                startChargeCounterUah = 500_000L,
                endChargeCounterUah = 5_500_000L,
                integratedMah = 5_000.0,
                avgPowerWatts = 15.0,
                peakPowerWatts = 18.0,
                peakPowerLevelPct = 20,
                maxTempC = 36.0,
                peakTempLevelPct = 40,
                pluggedType = PluggedType.AC,
                isValidForHealth = true,
                isOngoing = false,
            ),
        )

        // Second cycle (+5,000 mAh directly saved as closed) -> total 2 cycles
        repo.saveChargingSession(
            ChargingSession(
                startTimeMs = 200_000L,
                endTimeMs = 300_000L,
                startLevelPct = 5,
                endLevelPct = 100,
                startChargeCounterUah = 250_000L,
                endChargeCounterUah = 5_250_000L,
                integratedMah = 5_000.0,
                avgPowerWatts = 15.0,
                peakPowerWatts = 18.0,
                peakPowerLevelPct = 20,
                maxTempC = 36.0,
                peakTempLevelPct = 40,
                pluggedType = PluggedType.AC,
                isValidForHealth = true,
                isOngoing = false,
            ),
        )

        // Clear charge history deletes DB rows -> cycles MUST stay 2!
        repo.clearChargeHistory()
        db.sessionDao().deleteOldChargingSessions(Long.MAX_VALUE)

        repo.observeHealthSummary().test {
            val summary = awaitItem()
            assertEquals(2, summary.chargeCycles)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `saveHealthMeasurement skips duplicate rows for the same sessionId`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { tempFolder.newFile("session_health_dup.preferences_pb") },
        )
        val prefs = PreferencesDataSource(dataStore)
        prefs.setDetectedDesignCapacity(5_000)

        val liveFlow = MutableStateFlow(
            BatterySnapshot(
                timestampMs = 500_000L,
                levelPercent = 100,
                voltageMv = 4_300,
                rawCurrentUa = 0L,
                normalizedCurrentUa = 0L,
                powerMw = 0,
                tempDeciC = 300,
                chargeCounterUah = 4_800_000L,
                energyCounterNwh = 0L,
                status = ChargeStatus.FULL,
                pluggedType = PluggedType.AC,
                healthCondition = ThermalCondition.GOOD,
                technology = "Li-poly",
                hardwareCycleCount = null,
                systemChargeTimeRemainingMs = null,
                isScreenOn = true,
            ),
        )
        val telemetryRepo = mockk<BatteryTelemetryRepository> {
            every { liveSnapshot } returns liveFlow
        }
        val repo = DefaultSessionRepository(
            sessionDao = db.sessionDao(),
            preferencesDataSource = prefs,
            telemetryRepository = telemetryRepo,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
        )

        val first = repo.saveHealthMeasurement(
            HealthMeasurement(
                sessionId = 42L,
                timestampMs = 400_000L,
                measuredCapMah = 4_800,
                designCapMah = 5_000,
                healthPercent = 96,
                measuredAtPct = 100,
                deltaSocPct = 70,
                cycleCount = 10,
            ),
        )
        val duplicate = repo.saveHealthMeasurement(
            HealthMeasurement(
                sessionId = 42L,
                timestampMs = 500_000L,
                measuredCapMah = 4_850,
                designCapMah = 5_000,
                healthPercent = 97,
                measuredAtPct = 100,
                deltaSocPct = 70,
                cycleCount = 10,
            ),
        )

        assertTrue(first > 0L)
        assertEquals(0L, duplicate)
        repo.observeHealthSummary().test {
            val summary = awaitItem()
            assertEquals(1, summary.validSessionCount)
            assertEquals(1, summary.historyTrend.size)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `closeOngoingSessions records accumulated cycle mAh once when closing active charging session`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val dataStore = PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { tempFolder.newFile("close_ongoing_cycles.preferences_pb") },
        )
        val prefs = PreferencesDataSource(dataStore)
        prefs.setDetectedDesignCapacity(5_000)

        val liveFlow = MutableStateFlow(
            BatterySnapshot(
                timestampMs = 500_000L,
                levelPercent = 100,
                voltageMv = 4_200,
                rawCurrentUa = 0L,
                normalizedCurrentUa = 0L,
                powerMw = 0,
                tempDeciC = 320,
                chargeCounterUah = 5_000_000L,
                energyCounterNwh = 0L,
                status = ChargeStatus.DISCHARGING,
                pluggedType = PluggedType.NONE,
                healthCondition = ThermalCondition.GOOD,
                technology = "Li-poly",
                hardwareCycleCount = null,
                systemChargeTimeRemainingMs = null,
                isScreenOn = true,
            ),
        )
        val telemetryRepo = mockk<BatteryTelemetryRepository> {
            every { liveSnapshot } returns liveFlow
        }
        val repo = DefaultSessionRepository(
            sessionDao = db.sessionDao(),
            preferencesDataSource = prefs,
            telemetryRepository = telemetryRepo,
            ioDispatcher = dispatcher,
            defaultDispatcher = dispatcher,
        )

        repo.saveChargingSession(
            ChargingSession(
                startTimeMs = 1_000L,
                endTimeMs = 100_000L,
                startLevelPct = 0,
                endLevelPct = 100,
                startChargeCounterUah = 500_000L,
                endChargeCounterUah = 5_500_000L,
                integratedMah = 5_000.0,
                avgPowerWatts = 18.0,
                peakPowerWatts = 22.0,
                peakPowerLevelPct = 20,
                maxTempC = 37.0,
                peakTempLevelPct = 40,
                pluggedType = PluggedType.AC,
                isValidForHealth = true,
                isOngoing = true,
            ),
        )

        repo.closeOngoingSessions(endTimeMs = 120_000L)
        repo.closeOngoingSessions(endTimeMs = 140_000L)
        repo.clearChargeHistory()

        repo.observeHealthSummary().test {
            val summary = awaitItem()
            assertEquals(1, summary.chargeCycles)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
