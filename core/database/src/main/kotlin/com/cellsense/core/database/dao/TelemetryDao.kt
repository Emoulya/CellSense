package com.cellsense.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.cellsense.core.database.entity.TelemetrySampleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TelemetryDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSamples(samples: List<TelemetrySampleEntity>)

    @Query(
        """
        SELECT * FROM telemetry_samples
        WHERE timestampMs >= :sinceMs AND resolutionTier <= :maxTier
        ORDER BY timestampMs ASC
        """,
    )
    fun observeSamplesSince(sinceMs: Long, maxTier: Int = 2): Flow<List<TelemetrySampleEntity>>

    @Query(
        """
        SELECT * FROM telemetry_samples
        WHERE timestampMs BETWEEN :startMs AND :endMs
        ORDER BY timestampMs ASC
        """,
    )
    fun observeSamplesInRange(startMs: Long, endMs: Long): Flow<List<TelemetrySampleEntity>>

    @Query(
        """
        SELECT * FROM telemetry_samples
        WHERE resolutionTier = 0 AND timestampMs < :olderThanMs
        ORDER BY timestampMs ASC
        LIMIT :limit
        """,
    )
    suspend fun getRawSamplesOlderThan(olderThanMs: Long, limit: Int = 5_000): List<TelemetrySampleEntity>

    @Query(
        """
        SELECT * FROM telemetry_samples
        WHERE resolutionTier = 1 AND timestampMs < :olderThanMs
        ORDER BY timestampMs ASC
        LIMIT :limit
        """,
    )
    suspend fun getTier1SamplesOlderThan(olderThanMs: Long, limit: Int = 5_000): List<TelemetrySampleEntity>

    @Query("DELETE FROM telemetry_samples WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Transaction
    suspend fun replaceSamples(
        newRows: List<TelemetrySampleEntity>,
        oldIds: List<Long>,
    ) {
        if (newRows.isNotEmpty()) {
            insertSamples(newRows)
        }
        oldIds.chunked(900).forEach { chunk ->
            deleteByIds(chunk)
        }
    }

    @Query("DELETE FROM telemetry_samples WHERE timestampMs < :olderThanMs")
    suspend fun deleteOlderThan(olderThanMs: Long)

    @Query("SELECT COUNT(*) FROM telemetry_samples")
    suspend fun countAll(): Int
}
