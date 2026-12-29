package com.cellsense.core.data.repository

import com.cellsense.core.common.di.DefaultDispatcher
import com.cellsense.core.common.di.IoDispatcher
import com.cellsense.core.data.mapper.toDomain
import com.cellsense.core.database.dao.SessionDao
import com.cellsense.core.database.dao.UsageDao
import com.cellsense.core.database.entity.AppDrainDailyEntity
import com.cellsense.core.database.entity.DailyScreenUsageEntity
import com.cellsense.core.database.entity.DischargeSessionEntity
import com.cellsense.core.domain.repository.ForegroundAppSource
import com.cellsense.core.domain.repository.UsageRepository
import com.cellsense.core.model.AppUsageDrain
import com.cellsense.core.model.AppUsageHistory
import com.cellsense.core.model.DailyAppUsageDetail
import com.cellsense.core.model.DailyScreenUsage
import com.cellsense.core.model.ForegroundUsageSlice
import com.cellsense.core.model.ScreenOnSource
import com.cellsense.core.model.SystemDailyUsageSummary
import com.cellsense.core.model.UsageBucketKind
import kotlinx.coroutines.CancellationException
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
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToLong

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class DefaultUsageRepository internal constructor(
    private val usageDao: UsageDao,
    private val sessionDao: SessionDao,
    private val foregroundAppSource: ForegroundAppSource,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    private val epochDayProvider: () -> Long,
) : UsageRepository {

    @Inject
    constructor(
        usageDao: UsageDao,
        sessionDao: SessionDao,
        foregroundAppSource: ForegroundAppSource,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
        @DefaultDispatcher defaultDispatcher: CoroutineDispatcher,
    ) : this(
        usageDao = usageDao,
        sessionDao = sessionDao,
        foregroundAppSource = foregroundAppSource,
        ioDispatcher = ioDispatcher,
        defaultDispatcher = defaultDispatcher,
        epochDayProvider = { LocalDate.now().toEpochDay() },
    )

    private data class PendingDailyDelta(
        var screenOnMs: Long = 0L,
        var screenOffMs: Long = 0L,
        var drainMah: Double = 0.0,
        var monitoredMs: Long = 0L,
    )

    private data class PendingAppDelta(
        var appLabel: String,
        var foregroundMs: Long = 0L,
        var measuredForegroundMs: Long = 0L,
        var measuredMah: Double = 0.0,
        var isSystemOrBackground: Boolean,
    )

    private val currentEpochDayFlow = MutableStateFlow(epochDayProvider())
    private val systemSummariesFlow = MutableStateFlow<Map<Long, SystemDailyUsageSummary>>(emptyMap())

    private val bufferMutex = Mutex()
    private val dbMutex = Mutex()
    private val checkedClosedDays = ConcurrentHashMap.newKeySet<Long>()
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
                    val hasSys = sys != null && sys.screenOnMs > 0L
                    DailyScreenUsage(
                        epochDay = day,
                        screenOnMs = if (hasSys) sys.screenOnMs else (db?.screenOnMs ?: 0L),
                        screenOffMs = db?.screenOffMs ?: 0L,
                        totalDrainMah = db?.totalDrainMah ?: 0.0,
                        screenOnSource = if (hasSys) {
                            ScreenOnSource.SYSTEM_EVENTS
                        } else {
                            db?.screenOnSource ?: ScreenOnSource.SERVICE_TICKS
                        },
                        monitoredMs = db?.monitoredMs ?: 0L,
                    )
                }
            }
        }.flowOn(defaultDispatcher)
    }

    override fun observeAppUsageBreakdown(days: Int): Flow<List<AppUsageDrain>> {
        val spanDays = (days - 1).coerceAtLeast(0)
        return currentEpochDayFlow.flatMapLatest { today ->
            val since = today - spanDays
            val sinceMs = LocalDate.ofEpochDay(since).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            combine(
                usageDao.observeAppDrainSince(since),
                systemSummariesFlow,
                sessionDao.observeDischargeSessionsSince(sinceMs),
            ) { dbEntries, sysSummaries, dischargeSessions ->
                val dbByDay = dbEntries.groupBy { it.epochDay }
                val globalRateMa = computeGlobalScreenOnRateMa(dischargeSessions)
                val aggregated = HashMap<String, AppUsageDrain>()

                for (day in (since..today)) {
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
                            mergeAppAggregate(existing, row)
                        }
                    }
                }
                aggregated.values.map { enrichAppDrain(it, globalRateMa) }
            }
        }.flowOn(defaultDispatcher)
    }

    override fun observeAppUsageBreakdownForDay(epochDay: Long): Flow<List<AppUsageDrain>> {
        val dayStartMs = LocalDate.ofEpochDay(epochDay).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return combine(
            usageDao.observeAppDrainForDay(epochDay),
            systemSummariesFlow,
            sessionDao.observeDischargeSessionsSince(dayStartMs - DAY_LOOKBACK_FOR_RATE_MS),
        ) { dayEntries, sysSummaries, dischargeSessions ->
            val globalRateMa = computeGlobalScreenOnRateMa(dischargeSessions)
            mergeDayApps(
                epochDay = epochDay,
                dbEntries = dayEntries,
                sysSummary = sysSummaries[epochDay],
            ).map { enrichAppDrain(it, globalRateMa) }
        }.flowOn(defaultDispatcher)
    }

    override fun observeAppUsageHistory(packageName: String, days: Int): Flow<AppUsageHistory> {
        val spanDays = (days - 1).coerceAtLeast(0)
        return currentEpochDayFlow.flatMapLatest { today ->
            val since = today - spanDays
            val sinceMs = LocalDate.ofEpochDay(since).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val appFlow = if (packageName == SCREEN_OFF_STANDBY_PKG) {
                usageDao.observeAppDrainSince(since)
            } else {
                usageDao.observeAppDrainForPackage(packageName, since)
            }
            combine(
                usageDao.observeDailyScreenUsageSince(since),
                appFlow,
                systemSummariesFlow,
                sessionDao.observeDischargeSessionsSince(sinceMs),
            ) { dbDailyEntries, dbAppEntries, sysSummaries, dischargeSessions ->
                val dailyByDay = dbDailyEntries.associateBy { it.epochDay }
                val appsByDay = dbAppEntries.groupBy { it.epochDay }
                val globalOnRateMa = computeGlobalScreenOnRateMa(dischargeSessions)
                val globalOffRateMa = computeGlobalScreenOffRateMa(dischargeSessions)

                var resolvedLabel: String? = null
                var resolvedBucketKind: UsageBucketKind? = null
                var aggregateRow: AppUsageDrain? = null
                var sevenDayScreenOnMs = 0L
                var sevenDayScreenOffMs = 0L
                val dailyDetails = ArrayList<DailyAppUsageDetail>(spanDays + 1)

                for (day in (since..today)) {
                    val sysSummary = sysSummaries[day]
                    val dbDaily = dailyByDay[day]?.toDomain()
                    val dayMerged = mergeDayApps(
                        epochDay = day,
                        dbEntries = appsByDay[day].orEmpty(),
                        sysSummary = sysSummary,
                    )
                    val rawDayApp = dayMerged.firstOrNull { it.packageName == packageName }
                        ?: if (packageName == SCREEN_OFF_STANDBY_PKG) {
                            dayMerged.firstOrNull { it.bucketKind == UsageBucketKind.LEGACY_SYSTEM_BACKGROUND }
                                ?.copy(packageName = SCREEN_OFF_STANDBY_PKG, bucketKind = UsageBucketKind.SCREEN_OFF_STANDBY, foregroundMs = 0L)
                        } else {
                            null
                        }
                    val enrichedDayApp = rawDayApp?.let { enrichAppDrain(it, globalOnRateMa) }
                    if (rawDayApp != null) {
                        if (resolvedLabel == null && rawDayApp.appLabel.isNotBlank()) {
                            resolvedLabel = rawDayApp.appLabel
                        }
                        if (resolvedBucketKind == null) {
                            resolvedBucketKind = rawDayApp.bucketKind
                        }
                        aggregateRow = if (aggregateRow == null) rawDayApp else mergeAppAggregate(aggregateRow, rawDayApp)
                    }

                    val hasSysScreenOn = sysSummary != null && sysSummary.screenOnMs > 0L
                    val dayScreenOnMs = if (hasSysScreenOn) sysSummary.screenOnMs else (dbDaily?.screenOnMs ?: 0L)
                    val dayScreenOffMs = dbDaily?.screenOffMs ?: 0L
                    sevenDayScreenOnMs += dayScreenOnMs
                    sevenDayScreenOffMs += dayScreenOffMs

                    dailyDetails += DailyAppUsageDetail(
                        epochDay = day,
                        appUsage = enrichedDayApp,
                        dayScreenOnMs = dayScreenOnMs,
                        dayScreenOffMs = dayScreenOffMs,
                        dayTotalDrainMah = dbDaily?.totalDrainMah ?: 0.0,
                    )
                }

                val bucket = resolvedBucketKind ?: when (packageName) {
                    SCREEN_OFF_STANDBY_PKG -> UsageBucketKind.SCREEN_OFF_STANDBY
                    SYSTEM_LAUNCHER_PKG -> UsageBucketKind.SYSTEM_LAUNCHER
                    SYSTEM_BACKGROUND_PKG -> UsageBucketKind.LEGACY_SYSTEM_BACKGROUND
                    else -> UsageBucketKind.USER_APP
                }
                AppUsageHistory(
                    packageName = packageName,
                    appLabel = resolvedLabel ?: packageName,
                    bucketKind = bucket,
                    days = dailyDetails,
                    sevenDaySummary = aggregateRow?.let { enrichAppDrain(it, globalOnRateMa) },
                    sevenDayScreenOnMs = sevenDayScreenOnMs,
                    sevenDayScreenOffMs = sevenDayScreenOffMs,
                    deviceScreenOnAvgMa = globalOnRateMa,
                    deviceScreenOffAvgMa = globalOffRateMa,
                )
            }
        }.flowOn(defaultDispatcher)
    }

    override fun hasUsageAccessPermission(): Boolean = foregroundAppSource.hasUsageAccess()

    override suspend fun refreshSystemUsageSnapshot(days: Int) {
        flushUsageBuffer()
        val today = epochDayProvider()
        if (currentEpochDayFlow.value != today) {
            currentEpochDayFlow.value = today
        }
        if (!foregroundAppSource.hasUsageAccess()) {
            checkedClosedDays.clear()
            systemSummariesFlow.value = emptyMap()
            return
        }

        val since = today - (days - 1).coerceAtLeast(0)
        val candidateDays = (since..today).toList()

        // Query today plus any closed past day not yet finalized (code = 2) or using older attribution.
        val daysToQuery = withContext(ioDispatcher) {
            candidateDays.filter { day ->
                if (day == today) return@filter true
                if (day in checkedClosedDays) return@filter false
                val existingDaily = usageDao.getDailyScreenUsage(day)
                val existingApps = usageDao.getAppDrainForDay(day)
                val finalized = existingDaily?.screenOnSource == ScreenOnSource.FINALIZED_SYSTEM_EVENTS_CODE &&
                    existingApps.all { it.attributionVersion >= CURRENT_ATTRIBUTION_VERSION }
                !finalized
            }
        }
        if (daysToQuery.isEmpty()) return

        val fetched = runCatching {
            foregroundAppSource.querySystemUsageForDays(daysToQuery)
        }.getOrNull() ?: return

        for (day in daysToQuery) {
            if (day < today) checkedClosedDays += day
        }

        if (fetched.isNotEmpty()) {
            val mergedMem = HashMap(systemSummariesFlow.value)
            mergedMem.putAll(fetched)
            systemSummariesFlow.value = mergedMem
            persistReconciledDays(fetched, todayEpochDay = today)
        }
    }

    override suspend fun recordUsageSlices(
        slices: List<ForegroundUsageSlice>,
        totalDrainMah: Double,
        monitoredDeltaMs: Long,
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
                val sliceDrain = if (slice.isDrainMeasured) positiveDrain * fraction else 0.0
                val sliceMonitoredMs = (monitoredDeltaMs.coerceAtLeast(0L) * fraction).roundToLong()

                val daily = pendingDailyDeltas.getOrPut(slice.epochDay) { PendingDailyDelta() }
                if (slice.isScreenOn) {
                    daily.screenOnMs += dur
                } else {
                    daily.screenOffMs += dur
                    shouldFlushNow = true
                }
                daily.drainMah += sliceDrain
                daily.monitoredMs += sliceMonitoredMs

                val targetPkg = when {
                    !slice.isScreenOn -> SCREEN_OFF_STANDBY_PKG
                    slice.isLauncherOrSystemOverlay || slice.packageName.isNullOrBlank() -> SYSTEM_LAUNCHER_PKG
                    else -> slice.packageName!!
                }
                val isSystem = targetPkg == SCREEN_OFF_STANDBY_PKG || targetPkg == SYSTEM_LAUNCHER_PKG
                val targetLabel = when (targetPkg) {
                    SCREEN_OFF_STANDBY_PKG -> SCREEN_OFF_STANDBY_LABEL
                    SYSTEM_LAUNCHER_PKG -> SYSTEM_LAUNCHER_LABEL
                    else -> slice.appLabel ?: targetPkg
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
                    if (slice.isDrainMeasured) {
                        appDelta.measuredForegroundMs += dur
                    }
                }
                if (slice.isDrainMeasured) {
                    appDelta.measuredMah += sliceDrain
                }
            }

            if (lastFlushTimestampMs == 0L) {
                lastFlushTimestampMs = now
            }
            if ((now - lastFlushTimestampMs) >= FLUSH_INTERVAL_MS) {
                shouldFlushNow = true
            }
        }

        val today = epochDayProvider()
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

        try {
            withContext(ioDispatcher) {
                dbMutex.withLock {
                    val dailyEntities = dailySnapshot.map { (epochDay, delta) ->
                        val existing = usageDao.getDailyScreenUsage(epochDay)
                            ?: DailyScreenUsageEntity(epochDay, 0L, 0L, 0.0)
                        val updatedScreenOn = if (existing.screenOnSource != ScreenOnSource.SERVICE_TICKS.code) {
                            existing.screenOnMs
                        } else {
                            existing.screenOnMs + delta.screenOnMs
                        }
                        existing.copy(
                            screenOnMs = updatedScreenOn,
                            screenOffMs = existing.screenOffMs + delta.screenOffMs,
                            totalDrainMah = existing.totalDrainMah + delta.drainMah,
                            monitoredMs = existing.monitoredMs + delta.monitoredMs,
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
                            measuredForegroundMs = (existing?.measuredForegroundMs ?: 0L) + delta.measuredForegroundMs,
                            launchCount = existing?.launchCount ?: 0,
                            lastUsedMs = existing?.lastUsedMs,
                            attributionVersion = CURRENT_ATTRIBUTION_VERSION,
                        )
                    }

                    usageDao.applyUsageBatch(
                        dailyEntries = dailyEntities,
                        appEntries = appEntities,
                    )
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            restorePendingUsageDeltas(dailySnapshot, appSnapshot)
            throw e
        }
    }

    private suspend fun restorePendingUsageDeltas(
        dailySnapshot: Map<Long, PendingDailyDelta>,
        appSnapshot: Map<Pair<Long, String>, PendingAppDelta>,
    ) {
        bufferMutex.withLock {
            for ((day, failed) in dailySnapshot) {
                if (pendingDailyDeltas.size >= MAX_RETRY_USAGE_KEYS && day !in pendingDailyDeltas) break
                val target = pendingDailyDeltas.getOrPut(day) { PendingDailyDelta() }
                target.screenOnMs += failed.screenOnMs
                target.screenOffMs += failed.screenOffMs
                target.drainMah += failed.drainMah
                target.monitoredMs += failed.monitoredMs
            }
            for ((key, failed) in appSnapshot) {
                if (pendingAppDeltas.size >= MAX_RETRY_USAGE_KEYS && key !in pendingAppDeltas) break
                val target = pendingAppDeltas.getOrPut(key) {
                    PendingAppDelta(
                        appLabel = failed.appLabel,
                        isSystemOrBackground = failed.isSystemOrBackground,
                    )
                }
                target.foregroundMs += failed.foregroundMs
                target.measuredForegroundMs += failed.measuredForegroundMs
                target.measuredMah += failed.measuredMah
            }
        }
    }

    private suspend fun persistReconciledDays(
        summaries: Map<Long, SystemDailyUsageSummary>,
        todayEpochDay: Long,
    ) {
        withContext(ioDispatcher) {
            for ((day, summary) in summaries) {
                if (summary.screenOnMs <= 0L && summary.apps.isEmpty()) continue
                dbMutex.withLock {
                    val existingDaily = usageDao.getDailyScreenUsage(day)
                    val existingApps = usageDao.getAppDrainForDay(day)
                    val byPkg = existingApps.associateBy { it.packageName }

                    val screenSourceCode = if (day < todayEpochDay) {
                        ScreenOnSource.FINALIZED_SYSTEM_EVENTS_CODE
                    } else {
                        ScreenOnSource.SYSTEM_EVENTS.code
                    }
                    val dailyEntity = DailyScreenUsageEntity(
                        epochDay = day,
                        screenOnMs = summary.screenOnMs,
                        screenOffMs = existingDaily?.screenOffMs ?: 0L,
                        totalDrainMah = existingDaily?.totalDrainMah ?: 0.0,
                        screenOnSource = screenSourceCode,
                        monitoredMs = existingDaily?.monitoredMs ?: 0L,
                    )

                    val upserts = ArrayList<AppDrainDailyEntity>(summary.apps.size + 2)
                    val sysPkgSet = HashSet<String>(summary.apps.size * 2)

                    for (sysApp in summary.apps) {
                        sysPkgSet += sysApp.packageName
                        val prev = byPkg[sysApp.packageName]
                        val keepMeasuredFg = if (prev != null && prev.attributionVersion >= CURRENT_ATTRIBUTION_VERSION) {
                            prev.measuredForegroundMs
                        } else {
                            0L
                        }
                        upserts += AppDrainDailyEntity(
                            epochDay = day,
                            packageName = sysApp.packageName,
                            appLabel = sysApp.appLabel,
                            foregroundMs = sysApp.foregroundMs,
                            measuredMah = prev?.measuredMah ?: 0.0,
                            isSystemOrBackground = false,
                            measuredForegroundMs = keepMeasuredFg,
                            launchCount = maxOf(prev?.launchCount ?: 0, sysApp.launchCount),
                            lastUsedMs = maxNullable(prev?.lastUsedMs, sysApp.lastUsedMs),
                            attributionVersion = CURRENT_ATTRIBUTION_VERSION,
                        )
                    }

                    val obsolete = ArrayList<String>()
                    var legacyFoldMah = 0.0
                    for ((pkg, prev) in byPkg) {
                        if (pkg in sysPkgSet || pkg == SCREEN_OFF_STANDBY_PKG || pkg == SYSTEM_LAUNCHER_PKG) continue
                        if (pkg == SYSTEM_BACKGROUND_PKG) {
                            legacyFoldMah += prev.measuredMah
                            obsolete += pkg
                        } else if (prev.attributionVersion < CURRENT_ATTRIBUTION_VERSION || prev.isSystemOrBackground) {
                            // Clean up stale v1 launcher/overlay rows without polluting user list.
                            legacyFoldMah += prev.measuredMah
                            obsolete += pkg
                        }
                    }

                    val prevStandby = byPkg[SCREEN_OFF_STANDBY_PKG]
                    val standbyMah = (prevStandby?.measuredMah ?: 0.0) + legacyFoldMah
                    if (standbyMah > 0.0 || (existingDaily?.screenOffMs ?: 0L) > 0L) {
                        upserts += AppDrainDailyEntity(
                            epochDay = day,
                            packageName = SCREEN_OFF_STANDBY_PKG,
                            appLabel = SCREEN_OFF_STANDBY_LABEL,
                            foregroundMs = 0L,
                            measuredMah = standbyMah,
                            isSystemOrBackground = true,
                            measuredForegroundMs = 0L,
                            attributionVersion = CURRENT_ATTRIBUTION_VERSION,
                        )
                    }

                    val systemInteractiveMs = (summary.launcherScreenOnMs + summary.unattributedScreenOnMs)
                        .takeIf { it > 0L }
                        ?: (summary.screenOnMs - summary.apps.sumOf { it.foregroundMs }).coerceAtLeast(0L)
                    val prevLauncher = byPkg[SYSTEM_LAUNCHER_PKG]
                    val launcherMah = prevLauncher?.measuredMah ?: 0.0
                    if (systemInteractiveMs > 0L || launcherMah > 0.0) {
                        upserts += AppDrainDailyEntity(
                            epochDay = day,
                            packageName = SYSTEM_LAUNCHER_PKG,
                            appLabel = SYSTEM_LAUNCHER_LABEL,
                            foregroundMs = systemInteractiveMs,
                            measuredMah = launcherMah,
                            isSystemOrBackground = true,
                            measuredForegroundMs = prevLauncher?.measuredForegroundMs ?: 0L,
                            attributionVersion = CURRENT_ATTRIBUTION_VERSION,
                        )
                    }

                    usageDao.reconcileDay(
                        daily = dailyEntity,
                        upserts = upserts,
                        obsoletePackages = obsolete,
                    )
                }
            }
        }
    }

    private fun mergeDayApps(
        epochDay: Long,
        dbEntries: List<AppDrainDailyEntity>,
        sysSummary: SystemDailyUsageSummary?,
    ): List<AppUsageDrain> {
        if (sysSummary == null || (sysSummary.apps.isEmpty() && sysSummary.screenOnMs <= 0L)) {
            return dbEntries.map { it.toDomain() }
        }

        val dbByPkg = dbEntries.associateBy { it.packageName }
        val sysPkgSet = HashSet<String>(sysSummary.apps.size * 2)
        val merged = ArrayList<AppUsageDrain>(sysSummary.apps.size + 2)

        var userAppsForegroundMs = 0L
        for (sysApp in sysSummary.apps) {
            sysPkgSet += sysApp.packageName
            val dbRow = dbByPkg[sysApp.packageName]
            val keepMeasuredFg = if (dbRow != null && dbRow.attributionVersion >= CURRENT_ATTRIBUTION_VERSION) {
                dbRow.measuredForegroundMs
            } else {
                0L
            }
            userAppsForegroundMs += sysApp.foregroundMs
            merged += AppUsageDrain(
                epochDay = epochDay,
                packageName = sysApp.packageName,
                appLabel = sysApp.appLabel,
                foregroundMs = sysApp.foregroundMs,
                measuredMah = dbRow?.measuredMah ?: 0.0,
                isSystemOrBackground = false,
                measuredForegroundMs = keepMeasuredFg,
                launchCount = maxOf(dbRow?.launchCount ?: 0, sysApp.launchCount),
                lastUsedMs = maxNullable(dbRow?.lastUsedMs, sysApp.lastUsedMs),
                attributionVersion = CURRENT_ATTRIBUTION_VERSION,
                bucketKind = UsageBucketKind.USER_APP,
            )
        }

        var legacyStandbyMah = 0.0
        for ((pkg, dbRow) in dbByPkg) {
            if (pkg in sysPkgSet || pkg == SCREEN_OFF_STANDBY_PKG || pkg == SYSTEM_LAUNCHER_PKG) continue
            if (pkg == SYSTEM_BACKGROUND_PKG || dbRow.attributionVersion < CURRENT_ATTRIBUTION_VERSION || dbRow.isSystemOrBackground) {
                legacyStandbyMah += dbRow.measuredMah
            }
        }

        val standbyMah = (dbByPkg[SCREEN_OFF_STANDBY_PKG]?.measuredMah ?: 0.0) + legacyStandbyMah
        if (standbyMah > 0.0) {
            merged += AppUsageDrain(
                epochDay = epochDay,
                packageName = SCREEN_OFF_STANDBY_PKG,
                appLabel = SCREEN_OFF_STANDBY_LABEL,
                foregroundMs = 0L,
                measuredMah = standbyMah,
                isSystemOrBackground = true,
                attributionVersion = CURRENT_ATTRIBUTION_VERSION,
                bucketKind = UsageBucketKind.SCREEN_OFF_STANDBY,
            )
        }

        val launcherRow = dbByPkg[SYSTEM_LAUNCHER_PKG]
        val launcherMah = launcherRow?.measuredMah ?: 0.0
        val unattributedInteractiveMs = (sysSummary.launcherScreenOnMs + sysSummary.unattributedScreenOnMs)
            .takeIf { it > 0L }
            ?: (sysSummary.screenOnMs - userAppsForegroundMs).coerceAtLeast(0L)
        if (unattributedInteractiveMs > 0L || launcherMah > 0.0) {
            merged += AppUsageDrain(
                epochDay = epochDay,
                packageName = SYSTEM_LAUNCHER_PKG,
                appLabel = SYSTEM_LAUNCHER_LABEL,
                foregroundMs = unattributedInteractiveMs,
                measuredMah = launcherMah,
                isSystemOrBackground = true,
                measuredForegroundMs = launcherRow?.measuredForegroundMs ?: 0L,
                attributionVersion = CURRENT_ATTRIBUTION_VERSION,
                bucketKind = UsageBucketKind.SYSTEM_LAUNCHER,
            )
        }

        return merged
    }

    private fun enrichAppDrain(
        row: AppUsageDrain,
        globalScreenOnRateMa: Double?,
    ): AppUsageDrain {
        if (row.isSystemOrBackground || row.bucketKind != UsageBucketKind.USER_APP) {
            return row.copy(
                estimatedMah = row.measuredMah,
                isEstimated = false,
                isOutlier = false,
            )
        }

        val outlierDetected = isOutlierDrain(row)
        if (outlierDetected) {
            return row.copy(
                estimatedMah = row.measuredMah,
                isEstimated = false,
                isOutlier = true,
            )
        }

        val hasReliableRate = row.measuredForegroundMs >= MIN_MEASURED_FOR_RATE_MS
        val hasFallbackRate = globalScreenOnRateMa != null && row.foregroundMs > 0L && row.attributionVersion >= CURRENT_ATTRIBUTION_VERSION

        val (estimatedMah, isEstimated) = when {
            hasReliableRate -> {
                val rateMa = row.measuredMah / (row.measuredForegroundMs / 3_600_000.0)
                if (row.measuredForegroundMs < row.foregroundMs) {
                    maxOf(row.measuredMah, (row.foregroundMs / 3_600_000.0) * rateMa) to true
                } else {
                    row.measuredMah to false
                }
            }
            hasFallbackRate -> {
                maxOf(row.measuredMah, (row.foregroundMs / 3_600_000.0) * globalScreenOnRateMa) to true
            }
            else -> row.measuredMah to false
        }

        return row.copy(
            estimatedMah = estimatedMah,
            isEstimated = isEstimated,
            isOutlier = false,
        )
    }

    private fun isOutlierDrain(row: AppUsageDrain): Boolean {
        if (row.measuredMah <= 0.0) return false
        if (row.measuredForegroundMs >= OUTLIER_MIN_WINDOW_MS) {
            val impliedMa = row.measuredMah / (row.measuredForegroundMs / 3_600_000.0)
            if (impliedMa > OUTLIER_MAX_SCREEN_ON_MA) return true
        } else if (row.measuredForegroundMs == 0L && row.measuredMah > OUTLIER_UNMEASURED_MAX_MAH && row.foregroundMs <= 120_000L) {
            val effectiveHours = maxOf(row.foregroundMs, 30_000L) / 3_600_000.0
            if ((row.measuredMah / effectiveHours) > OUTLIER_MAX_SCREEN_ON_MA) return true
        }
        return false
    }

    private fun mergeAppAggregate(existing: AppUsageDrain, row: AppUsageDrain): AppUsageDrain =
        existing.copy(
            epochDay = maxOf(existing.epochDay, row.epochDay),
            foregroundMs = existing.foregroundMs + row.foregroundMs,
            measuredForegroundMs = existing.measuredForegroundMs + row.measuredForegroundMs,
            measuredMah = existing.measuredMah + row.measuredMah,
            launchCount = existing.launchCount + row.launchCount,
            lastUsedMs = maxNullable(existing.lastUsedMs, row.lastUsedMs),
            attributionVersion = maxOf(existing.attributionVersion, row.attributionVersion),
        )

    private fun computeGlobalScreenOnRateMa(sessions: List<DischargeSessionEntity>): Double? {
        val totalMs = sessions.sumOf { it.screenOnDurationMs.coerceAtLeast(0L) }
        val totalMah = sessions.sumOf { it.screenOnUsedMah.coerceAtLeast(0.0) }
        if (totalMs < MIN_MEASURED_FOR_RATE_MS || totalMah <= 0.0) return null
        val rateMa = totalMah / (totalMs / 3_600_000.0)
        return rateMa.takeIf { it in 20.0..OUTLIER_MAX_SCREEN_ON_MA }
    }

    private fun computeGlobalScreenOffRateMa(sessions: List<DischargeSessionEntity>): Double? {
        val totalMs = sessions.sumOf { it.screenOffDurationMs.coerceAtLeast(0L) }
        val totalMah = sessions.sumOf { it.screenOffUsedMah.coerceAtLeast(0.0) }
        if (totalMs < MIN_MEASURED_FOR_RATE_MS || totalMah <= 0.0) return null
        val rateMa = totalMah / (totalMs / 3_600_000.0)
        return rateMa.takeIf { it in 1.0..OUTLIER_MAX_SCREEN_ON_MA }
    }

    private fun maxNullable(a: Long?, b: Long?): Long? = when {
        a == null -> b
        b == null -> a
        else -> maxOf(a, b)
    }

    companion object {
        const val CURRENT_ATTRIBUTION_VERSION = 2
        const val SYSTEM_BACKGROUND_PKG = "com.cellsense.system_background"
        const val SCREEN_OFF_STANDBY_PKG = "com.cellsense.screen_off_standby"
        const val SYSTEM_LAUNCHER_PKG = "com.cellsense.system_launcher"
        private const val SCREEN_OFF_STANDBY_LABEL = "Screen-off & Standby"
        private const val SYSTEM_LAUNCHER_LABEL = "System & Launcher"
        private const val FLUSH_INTERVAL_MS = 10_000L
        private const val MIN_MEASURED_FOR_RATE_MS = 5 * 60_000L
        private const val OUTLIER_MIN_WINDOW_MS = 30_000L
        private const val OUTLIER_MAX_SCREEN_ON_MA = com.cellsense.core.model.UsageAttributionLimits.OUTLIER_MAX_SCREEN_ON_MA
        private const val OUTLIER_UNMEASURED_MAX_MAH = 25.0
        private const val DAY_LOOKBACK_FOR_RATE_MS = 86_400_000L
        private const val MAX_RETRY_USAGE_KEYS = 2_000
    }
}
