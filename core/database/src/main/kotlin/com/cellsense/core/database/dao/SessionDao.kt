package com.cellsense.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.cellsense.core.database.entity.ChargingSessionEntity
import com.cellsense.core.database.entity.DischargeSessionEntity
import com.cellsense.core.database.entity.HealthMeasurementEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChargingSession(session: ChargingSessionEntity): Long

    @Update
    suspend fun updateChargingSession(session: ChargingSessionEntity)

    @Query("SELECT * FROM charging_sessions WHERE isOngoing = 1 ORDER BY startTimeMs DESC LIMIT 1")
    suspend fun getOngoingChargingSession(): ChargingSessionEntity?

    @Query("SELECT * FROM charging_sessions WHERE id = :id LIMIT 1")
    suspend fun getChargingSessionById(id: Long): ChargingSessionEntity?

    @Query("SELECT * FROM charging_sessions WHERE isOngoing = 0")
    suspend fun getClosedChargingSessions(): List<ChargingSessionEntity>

    @Query("SELECT * FROM charging_sessions ORDER BY startTimeMs DESC LIMIT 1")
    fun observeLatestChargingSession(): Flow<ChargingSessionEntity?>

    @Query("SELECT * FROM charging_sessions WHERE startTimeMs >= :sinceMs ORDER BY startTimeMs DESC")
    fun observeChargingSessionsSince(sinceMs: Long): Flow<List<ChargingSessionEntity>>

    @Query("SELECT COUNT(*) FROM charging_sessions")
    fun observeChargingSessionCount(): Flow<Int>

    @Query("DELETE FROM charging_sessions")
    suspend fun clearAllChargingSessions()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDischargeSession(session: DischargeSessionEntity): Long

    @Update
    suspend fun updateDischargeSession(session: DischargeSessionEntity)

    @Query("SELECT * FROM discharge_sessions WHERE isOngoing = 1 ORDER BY startTimeMs DESC LIMIT 1")
    suspend fun getOngoingDischargeSession(): DischargeSessionEntity?

    @Query("SELECT * FROM discharge_sessions WHERE id = :id LIMIT 1")
    fun observeDischargeSessionById(id: Long): Flow<DischargeSessionEntity?>

    @Query("SELECT * FROM discharge_sessions ORDER BY startTimeMs DESC LIMIT 1")
    fun observeLatestDischargeSession(): Flow<DischargeSessionEntity?>

    @Query("SELECT * FROM discharge_sessions WHERE isOngoing = 0 ORDER BY startTimeMs DESC LIMIT 10")
    fun observeRecentCompletedDischargeSessions(): Flow<List<DischargeSessionEntity>>

    @Query("SELECT * FROM discharge_sessions WHERE startTimeMs >= :sinceMs ORDER BY startTimeMs DESC")
    fun observeDischargeSessionsSince(sinceMs: Long): Flow<List<DischargeSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHealthMeasurement(measurement: HealthMeasurementEntity): Long

    @Query("SELECT COUNT(*) FROM health_measurements WHERE sessionId = :sessionId")
    suspend fun countHealthMeasurementsForSession(sessionId: Long): Int

    @Query("SELECT * FROM health_measurements ORDER BY timestampMs ASC")
    fun observeHealthMeasurements(): Flow<List<HealthMeasurementEntity>>

    @Query("DELETE FROM charging_sessions WHERE endTimeMs < :olderThanMs AND isOngoing = 0")
    suspend fun deleteOldChargingSessions(olderThanMs: Long)

    @Query("DELETE FROM discharge_sessions WHERE endTimeMs < :olderThanMs AND isOngoing = 0")
    suspend fun deleteOldDischargeSessions(olderThanMs: Long)
}
