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
import com.cellsense.core.model.ForegroundUsageSlice
import com.cellsense.core.model.SystemDailyUsageSummary
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class DefaultUsageRepository @Inject constructor(
    private val usageDao: UsageDao,
    private val foregroundAppSource: ForegroundAppSource,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : UsageRepository {

    private data class PendingDailyDelta(
        var screenOnMs: Long = 0L,
        var screenOffMs: Long = 0L,
        var drainMah: Double = 0.0,
    )

    private data class PendingAppDelta(
        var appLabel: String,
        var foregroundMs: Long = 0L,
        var measuredMah: Double = 0.0,
        var isSystemOrBackground: Boolean,
    )

    private val currentEpochDayFlow = MutableStateFlow(LocalDate.now().toEpochDay())
    private val systemSummariesFlow = MutableStateFlow<Map<Long, SystemDailyUsageSummary>>(emptyMap())

    private val bufferMutex = Mutex()
    private val pendingDailyDeltas = HashMap<Long, PendingDailyDelta>()
    private val pendingAppDeltas = HashMap<Pair<Long, String>, PendingAppDelta>()
    private var lastFlushTimestampMs = 0L

    override fun observeDailyScreenUsage(days: Int): Flow<List<DailyScreenUsage>> {
        val spanDays = (days - 1).coerceAtLeast(0)
        return currentEpochDayFlow.flatMapLatest { today ->
            val since = today - spanDays
            combine(
                usageDao.observeDailyScreenUsageSince(since),
                systemSummariesFlow,
            ) { dbEntries, sysSummaries ->
                val byDay = dbEntries.associateBy { it.epochDay }
                (since..today).map { day ->
                    val db = byDay[day]?.toDomain()
                    val sys = sysSummaries[day]
                    DailyScreenUsage(
                        epochDay = day,
                        screenOnMs = when {
                            sys != null && sys.screenOnMs > 0L -> maxOf(sys.screenOnMs, db?.screenOnMs ?: 0L)
                            else -> db?.screenOnMs ?: 0L
                        },
                        screenOffMs = db?.screenOffMs ?: 0L,
                        totalDrainMah = db?.totalDrainMah ?: 0.0,
                    )
                }
            }
        }.flowOn(defaultDispatcher)
    }

    override fun observeAppUsageBreakdown(days: Int): Flow<List<AppUsageDrain>> {
        val spanDays = (days - 1).coerceAtLeast(0)
        return currentEpochDayFlow.flatMapLatest { today ->
            val since = today - spanDays
            combine(
                usageDao.observeAppDrainSince(since),
                systemSummariesFlow,
            ) { dbEntries, sysSummaries ->
                val dbByDay = dbEntries.groupBy { it.epochDay }
                val allDays = (since..today)
                val aggregated = HashMap<String, AppUsageDrain>()

                for (day in allDays) {
                    val dayMerged = mergeDayApps(
                        epochDay = day,
                        dbEntries = dbByDay[day].orEmpty(),
                        sysSummary = sysSummaries[day],
                    )
                    for (row in dayMerged) {
                        val existing = aggregated[row.packageName]
                        aggregated[row.packageName] = if (existing == null) {
                            row
                        } else {
                            existing.copy(
                                epochDay = maxOf(existing.epochDay, row.epochDay),
                                foregroundMs = existing.foregroundMs + row.foregroundMs,
                                measuredMah = existing.measuredMah + row.measuredMah,
                            )
                        }
                    }
                }
                aggregated.values.toList()
            }
        }.flowOn(defaultDispatcher)
    }

    override fun observeAppUsageBreakdownForDay(epochDay: Long): Flow<List<AppUsageDrain>> {
        return combine(
            usageDao.observeAppDrainSince(epochDay),
            systemSummariesFlow,
        ) { dbEntries, sysSummaries ->
            val dayEntries = dbEntries.filter { it.epochDay == epochDay }
            mergeDayApps(
                epochDay = epochDay,
                dbEntries = dayEntries,
                sysSummary = sysSummaries[epochDay],
            )
        }.flowOn(defaultDispatcher)
    }

    override fun hasUsageAccessPermission(): Boolean = foregroundAppSource.hasUsageAccess()

    override suspend fun refreshSystemUsageSnapshot(days: Int) {
        flushUsageBuffer()
        val today = LocalDate.now().toEpochDay()
        if (currentEpochDayFlow.value != today) {
            currentEpochDayFlow.value = today
        }
        if (!foregroundAppSource.hasUsageAccess()) {
            systemSummariesFlow.value = emptyMap()
            return
        }
        val since = today - (days - 1).coerceAtLeast(0)
        val epochDays = (since..today).toList()
        val fetched = runCatching {
            foregroundAppSource.querySystemUsageForDays(epochDays)
        }.getOrNull() ?: return
        if (fetched.isNotEmpty()) {
            systemSummariesFlow.value = fetched
        }
    }

    override suspend fun recordUsageSlices(
        slices: List<ForegroundUsageSlice>,
        totalDrainMah: Double,
    ) {
        if (slices.isEmpty()) return
        val totalDurationMs = slices.sumOf { it.durationMs.coerceAtLeast(0L) }
        if (totalDurationMs <= 0L) return

        val positiveDrain = totalDrainMah.coerceAtLeast(0.0)
        var shouldFlushNow = false
        val now = System.currentTimeMillis()

        bufferMutex.withLock {
            for (slice in slices) {
                val dur = slice.durationMs.coerceAtLeast(0L)
                if (dur <= 0L) continue
                val fraction = dur.toDouble() / totalDurationMs.toDouble()
                val sliceDrain = positiveDrain * fraction

                val daily = pendingDailyDeltas.getOrPut(slice.epochDay) { PendingDailyDelta() }
                if (slice.isScreenOn) {
                    daily.screenOnMs += dur
                } else {
                    daily.screenOffMs += dur
                    shouldFlushNow = true
                }
                daily.drainMah += sliceDrain

                val targetPkg = if (slice.isScreenOn && !slice.packageName.isNullOrBlank()) {
                    slice.packageName!!
                } else {
                    SYSTEM_BACKGROUND_PKG
                }
                val isSystem = targetPkg == SYSTEM_BACKGROUND_PKG
                val targetLabel = if (isSystem) {
                    SYSTEM_BACKGROUND_LABEL
                } else {
                    slice.appLabel ?: targetPkg
                }

                val key = slice.epochDay to targetPkg
                val appDelta = pendingAppDeltas.getOrPut(key) {
                    PendingAppDelta(
                        appLabel = targetLabel,
                        isSystemOrBackground = isSystem,
                    )
                }
                if (slice.isScreenOn) {
                    appDelta.foregroundMs += dur
                }
                appDelta.measuredMah += sliceDrain
            }

            if (lastFlushTimestampMs == 0L) {
                lastFlushTimestampMs = now
            }
            if ((now - lastFlushTimestampMs) >= FLUSH_INTERVAL_MS) {
                shouldFlushNow = true
            }
        }

        val today = LocalDate.now().toEpochDay()
        if (currentEpochDayFlow.value != today) {
            currentEpochDayFlow.value = today
        }

        if (shouldFlushNow) {
            flushUsageBuffer()
        }
    }

    override suspend fun flushUsageBuffer() {
        val dailySnapshot: Map<Long, PendingDailyDelta>
        val appSnapshot: Map<Pair<Long, String>, PendingAppDelta>

        bufferMutex.withLock {
            if (pendingDailyDeltas.isEmpty() && pendingAppDeltas.isEmpty()) return
            dailySnapshot = HashMap(pendingDailyDeltas)
            appSnapshot = HashMap(pendingAppDeltas)
            pendingDailyDeltas.clear()
            pendingAppDeltas.clear()
            lastFlushTimestampMs = System.currentTimeMillis()
        }

        withContext(ioDispatcher) {
            val dailyEntities = dailySnapshot.map { (epochDay, delta) ->
                val existing = usageDao.getDailyScreenUsage(epochDay)
                    ?: DailyScreenUsageEntity(epochDay, 0L, 0L, 0.0)
                existing.copy(
                    screenOnMs = existing.screenOnMs + delta.screenOnMs,
                    screenOffMs = existing.screenOffMs + delta.screenOffMs,
                    totalDrainMah = existing.totalDrainMah + delta.drainMah,
                )
            }

            val existingAppsByDay = HashMap<Long, Map<String, AppDrainDailyEntity>>()
            val daysToFetch = appSnapshot.keys.map { it.first }.distinct()
            for (day in daysToFetch) {
                existingAppsByDay[day] = usageDao.getAppDrainForDay(day).associateBy { it.packageName }
            }

            val appEntities = appSnapshot.map { (key, delta) ->
                val (epochDay, pkg) = key
                val existing = existingAppsByDay[epochDay]?.get(pkg)
                AppDrainDailyEntity(
                    epochDay = epochDay,
                    packageName = pkg,
                    appLabel = existing?.appLabel ?: delta.appLabel,
                    foregroundMs = (existing?.foregroundMs ?: 0L) + delta.foregroundMs,
                    measuredMah = (existing?.measuredMah ?: 0.0) + delta.measuredMah,
                    isSystemOrBackground = delta.isSystemOrBackground,
                )
            }

            usageDao.applyUsageBatch(
                dailyEntries = dailyEntities,
                appEntries = appEntities,
            )
        }
    }

    override suspend fun recordUsageInterval(
        epochDay: Long,
        deltaMs: Long,
        isScreenOn: Boolean,
        drainMah: Double,
        foregroundPackage: String?,
        foregroundLabel: String?,
    ) {
        if (deltaMs <= 0L) return
        recordUsageSlices(
            slices = listOf(
                ForegroundUsageSlice(
                    epochDay = epochDay,
                    packageName = foregroundPackage,
                    appLabel = foregroundLabel,
                    durationMs = deltaMs,
                    isScreenOn = isScreenOn,
                ),
            ),
            totalDrainMah = drainMah,
        )
        flushUsageBuffer()
    }

    private fun mergeDayApps(
        epochDay: Long,
        dbEntries: List<AppDrainDailyEntity>,
        sysSummary: SystemDailyUsageSummary?,
    ): List<AppUsageDrain> {
        if (sysSummary == null || sysSummary.apps.isEmpty()) {
            return dbEntries.map { it.toDomain() }
        }

        val dbByPkg = dbEntries.associateBy { it.packageName }
        val sysPkgSet = HashSet<String>(sysSummary.apps.size * 2)
        val merged = ArrayList<AppUsageDrain>(sysSummary.apps.size + 1)

        var userAppsForegroundMs = 0L
        for (sysApp in sysSummary.apps) {
            sysPkgSet += sysApp.packageName
            val dbRow = dbByPkg[sysApp.packageName]
            userAppsForegroundMs += sysApp.foregroundMs
            merged += AppUsageDrain(
                epochDay = epochDay,
                packageName = sysApp.packageName,
                appLabel = sysApp.appLabel,
                foregroundMs = sysApp.foregroundMs,
                measuredMah = dbRow?.measuredMah ?: 0.0,
                isSystemOrBackground = false,
            )
        }

        var systemMah = dbByPkg[SYSTEM_BACKGROUND_PKG]?.measuredMah ?: 0.0
        for ((pkg, dbRow) in dbByPkg) {
            if (pkg != SYSTEM_BACKGROUND_PKG && pkg !in sysPkgSet) {
                // Fold non-user overlay / launcher / standby drain recorded earlier into System & Background.
                systemMah += dbRow.measuredMah
            }
        }
        val unattributedInteractiveMs = (sysSummary.screenOnMs - userAppsForegroundMs).coerceAtLeast(0L)
        if (systemMah > 0.0 || unattributedInteractiveMs > 0L) {
            merged += AppUsageDrain(
                epochDay = epochDay,
                packageName = SYSTEM_BACKGROUND_PKG,
                appLabel = SYSTEM_BACKGROUND_LABEL,
                foregroundMs = unattributedInteractiveMs,
                measuredMah = systemMah,
                isSystemOrBackground = true,
            )
        }

        return merged
    }

    companion object {
        const val SYSTEM_BACKGROUND_PKG = "com.cellsense.system_background"
        private const val SYSTEM_BACKGROUND_LABEL = "System & Background"
        private const val FLUSH_INTERVAL_MS = 10_000L
    }
}
