package com.cellsense.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.cellsense.core.database.entity.AppDrainDailyEntity
import com.cellsense.core.database.entity.DailyScreenUsageEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface UsageDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyScreenUsage(entry: DailyScreenUsageEntity)

    @Query("SELECT * FROM daily_screen_usage WHERE epochDay = :epochDay LIMIT 1")
    suspend fun getDailyScreenUsage(epochDay: Long): DailyScreenUsageEntity?

    @Query("SELECT * FROM daily_screen_usage WHERE epochDay >= :sinceEpochDay ORDER BY epochDay ASC")
    fun observeDailyScreenUsageSince(sinceEpochDay: Long): Flow<List<DailyScreenUsageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAppDrain(entries: List<AppDrainDailyEntity>)

    @Query("SELECT * FROM app_drain_daily WHERE epochDay = :epochDay")
    suspend fun getAppDrainForDay(epochDay: Long): List<AppDrainDailyEntity>

    @Query("SELECT * FROM app_drain_daily WHERE epochDay >= :sinceEpochDay")
    fun observeAppDrainSince(sinceEpochDay: Long): Flow<List<AppDrainDailyEntity>>

    @Query("DELETE FROM daily_screen_usage WHERE epochDay < :olderThanEpochDay")
    suspend fun deleteOldDailyUsage(olderThanEpochDay: Long)

    @Query("DELETE FROM app_drain_daily WHERE epochDay < :olderThanEpochDay")
    suspend fun deleteOldAppDrain(olderThanEpochDay: Long)

    @Transaction
    suspend fun applyUsageBatch(
        dailyEntries: List<DailyScreenUsageEntity>,
        appEntries: List<AppDrainDailyEntity>,
    ) {
        dailyEntries.forEach { upsertDailyScreenUsage(it) }
        if (appEntries.isNotEmpty()) {
            upsertAppDrain(appEntries)
        }
    }
}
