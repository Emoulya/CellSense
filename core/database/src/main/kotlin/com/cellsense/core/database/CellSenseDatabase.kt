package com.cellsense.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    version = 3,
    exportSchema = true,
)
abstract class CellSenseDatabase : RoomDatabase() {
    abstract fun telemetryDao(): TelemetryDao
    abstract fun sessionDao(): SessionDao
    abstract fun usageDao(): UsageDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE app_drain_daily ADD COLUMN measuredForegroundMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE app_drain_daily ADD COLUMN launchCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE app_drain_daily ADD COLUMN lastUsedMs INTEGER")
                db.execSQL("ALTER TABLE app_drain_daily ADD COLUMN attributionVersion INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE daily_screen_usage ADD COLUMN screenOnSource INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE daily_screen_usage ADD COLUMN monitoredMs INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE charging_sessions ADD COLUMN powerWeightedMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE discharge_sessions ADD COLUMN tempWeightedMs INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
