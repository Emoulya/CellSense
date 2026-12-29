package com.cellsense.core.database.di

import android.content.Context
import androidx.room.Room
import com.cellsense.core.database.CellSenseDatabase
import com.cellsense.core.database.dao.SessionDao
import com.cellsense.core.database.dao.TelemetryDao
import com.cellsense.core.database.dao.UsageDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideCellSenseDatabase(
        @ApplicationContext context: Context,
    ): CellSenseDatabase = Room.databaseBuilder(
        context,
        CellSenseDatabase::class.java,
        "cellsense_telemetry.db",
    )
        .addMigrations(
            CellSenseDatabase.MIGRATION_1_2,
            CellSenseDatabase.MIGRATION_2_3,
        )
        .build()

    @Provides
    fun provideTelemetryDao(db: CellSenseDatabase): TelemetryDao = db.telemetryDao()

    @Provides
    fun provideSessionDao(db: CellSenseDatabase): SessionDao = db.sessionDao()

    @Provides
    fun provideUsageDao(db: CellSenseDatabase): UsageDao = db.usageDao()
}
