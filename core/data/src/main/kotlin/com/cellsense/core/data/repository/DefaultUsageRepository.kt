package com.cellsense.core.data.repository

import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.common.di.IoDispatcher
import com.cellsense.core.data.mapper.toDomain
import com.cellsense.core.database.dao.UsageDao
import com.cellsense.core.database.entity.AppDrainDailyEntity
import com.cellsense.core.database.entity.DailyScreenUsageEntity
import com.cellsense.core.domain.repository.ForegroundAppSource
import com.cellsense.core.domain.repository.UsageRepository
import com.cellsense.core.model.AppUsageDrain
import com.cellsense.core.model.DailyScreenUsage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DefaultUsageRepository @Inject constructor(
    private val usageDao: UsageDao,
    private val foregroundAppSource: ForegroundAppSource,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : UsageRepository {

    override fun observeDailyScreenUsage(days: Int): Flow<List<DailyScreenUsage>> {
        val today = LocalDate.now().toEpochDay()
        val since = today - (days - 1).coerceAtLeast(0)
        return usageDao.observeDailyScreenUsageSince(since)
            .map { entries ->
                val byDay = entries.associateBy { it.epochDay }
                (since..today).map { day ->
                    byDay[day]?.toDomain() ?: DailyScreenUsage(
                        epochDay = day,
                        screenOnMs = 0L,
                        screenOffMs = 0L,
                        totalDrainMah = 0.0,
                    )
                }
            }
            .flowOn(defaultDispatcher)
    }

    override fun observeAppUsageBreakdown(days: Int): Flow<List<AppUsageDrain>> {
        val since = LocalDate.now().toEpochDay() - (days - 1).coerceAtLeast(0)
        return usageDao.observeAppDrainSince(since)
            .map { entries ->
                entries.groupBy { it.packageName }
                    .map { (pkg, rows) ->
                        val first = rows.first()
                        AppUsageDrain(
                            epochDay = rows.maxOf { it.epochDay },
                            packageName = pkg,
                            appLabel = first.appLabel,
                            foregroundMs = rows.sumOf { it.foregroundMs },
                            measuredMah = rows.sumOf { it.measuredMah },
                            isSystemOrBackground = first.isSystemOrBackground,
                        )
                    }
            }
            .flowOn(defaultDispatcher)
    }

    override fun hasUsageAccessPermission(): Boolean = foregroundAppSource.hasUsageAccess()

    override suspend fun recordUsageInterval(
        epochDay: Long,
        deltaMs: Long,
        isScreenOn: Boolean,
        drainMah: Double,
        foregroundPackage: String?,
        foregroundLabel: String?,
    ) {
        if (deltaMs <= 0L) return
        withContext(ioDispatcher) {
            val existingDay = usageDao.getDailyScreenUsage(epochDay)
                ?: DailyScreenUsageEntity(epochDay, 0L, 0L, 0.0)
            usageDao.upsertDailyScreenUsage(
                existingDay.copy(
                    screenOnMs = existingDay.screenOnMs + if (isScreenOn) deltaMs else 0L,
                    screenOffMs = existingDay.screenOffMs + if (!isScreenOn) deltaMs else 0L,
                    totalDrainMah = existingDay.totalDrainMah + drainMah.coerceAtLeast(0.0),
                ),
            )

            val targetPkg = if (isScreenOn && !foregroundPackage.isNullOrBlank()) {
                foregroundPackage
            } else {
                SYSTEM_BACKGROUND_PKG
            }
            val targetLabel = if (targetPkg == SYSTEM_BACKGROUND_PKG) {
                "System & Background"
            } else {
                foregroundLabel ?: targetPkg
            }

            val dayApps = usageDao.getAppDrainForDay(epochDay)
            val existingApp = dayApps.firstOrNull { it.packageName == targetPkg }
            val updated = AppDrainDailyEntity(
                epochDay = epochDay,
                packageName = targetPkg,
                appLabel = targetLabel,
                foregroundMs = (existingApp?.foregroundMs ?: 0L) + if (isScreenOn) deltaMs else 0L,
                measuredMah = (existingApp?.measuredMah ?: 0.0) + drainMah.coerceAtLeast(0.0),
                isSystemOrBackground = targetPkg == SYSTEM_BACKGROUND_PKG,
            )
            usageDao.upsertAppDrain(listOf(updated))
        }
    }

    companion object {
        const val SYSTEM_BACKGROUND_PKG = "com.cellsense.system_background"
    }
}
