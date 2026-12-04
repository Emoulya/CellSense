package com.cellsense.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.cellsense.core.database.dao.SessionDao
import com.cellsense.core.database.dao.TelemetryDao
import com.cellsense.core.database.dao.UsageDao
import com.cellsense.core.database.entity.AppDrainDailyEntity
import com.cellsense.core.database.entity.ChargingSessionEntity
import com.cellsense.core.database.entity.DailyScreenUsageEntity
import com.cellsense.core.database.entity.DischargeSessionEntity
import com.cellsense.core.database.entity.HealthMeasurementEntity
import com.cellsense.core.database.entity.TelemetrySampleEntity

@Database(
    entities = [
        TelemetrySampleEntity::class,
        ChargingSessionEntity::class,
        DischargeSessionEntity::class,
        HealthMeasurementEntity::class,
        DailyScreenUsageEntity::class,
        AppDrainDailyEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class CellSenseDatabase : RoomDatabase() {
    abstract fun telemetryDao(): TelemetryDao
    abstract fun sessionDao(): SessionDao
    abstract fun usageDao(): UsageDao
}
