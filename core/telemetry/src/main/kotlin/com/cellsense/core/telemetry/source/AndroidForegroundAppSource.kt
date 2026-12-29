package com.cellsense.core.telemetry.source

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import com.cellsense.core.common.di.IoDispatcher
import com.cellsense.core.domain.repository.ForegroundAppSource
import com.cellsense.core.model.ForegroundUsageSlice
import com.cellsense.core.model.SystemDailyUsageSummary
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidForegroundAppSource @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ForegroundAppSource {

    private val appOpsManager = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
    private val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val packageManager = context.packageManager
    private data class CachedLabel(val label: String, val cachedAtMs: Long)
    private data class CachedLaunchers(val packages: Set<String>, val cachedAtMs: Long)

    private val labelCache = ConcurrentHashMap<String, CachedLabel>()
    private val cursorMutex = Mutex()
    private val liveCursor = UsageEventsReplayEngine.LiveCursor()

    @Volatile
    private var cachedLaunchers: CachedLaunchers? = null

    override fun hasUsageAccess(): Boolean {
        val manager = appOpsManager ?: return false
        val mode = when {
            Build.VERSION.SDK_INT >= 36 -> manager.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
                context.attributionTag,
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> @Suppress("DEPRECATION") manager.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
            else -> @Suppress("DEPRECATION") manager.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    override suspend fun getForegroundSlices(
        startMs: Long,
        endMs: Long,
        isScreenOn: Boolean,
    ): List<ForegroundUsageSlice> = withContext(ioDispatcher) {
        if (endMs <= startMs) return@withContext emptyList()
        if (!hasUsageAccess()) {
            return@withContext UsageEventsReplayEngine.splitByMidnight(
                startMs = startMs,
                endMs = endMs,
                packageName = null,
                appLabel = null,
                isScreenOn = isScreenOn,
            )
        }

        val stats = usageStatsManager ?: return@withContext UsageEventsReplayEngine.splitByMidnight(
            startMs = startMs,
            endMs = endMs,
            packageName = null,
            appLabel = null,
            isScreenOn = isScreenOn,
        )

        cursorMutex.withLock {
            val prevProcessed = liveCursor.lastProcessedTimestampMs
            val queryStart = if (prevProcessed == 0L) {
                startMs - INITIAL_SEED_LOOKBACK_MS
            } else {
                minOf(prevProcessed, startMs) - EVENT_OVERLAP_MARGIN_MS
            }
            val events = readReplayEvents(stats, queryStart.coerceAtLeast(0L), endMs)
            liveCursor.advanceAndSlice(
                events = events,
                sliceStartMs = startMs,
                sliceEndMs = endMs,
                isScreenOnNow = powerManager?.isInteractive ?: isScreenOn,
                launcherPackages = resolveLauncherPackages(),
                appLabelResolver = ::resolveAppLabel,
            )
        }
    }

    override suspend fun querySystemUsageForDays(
        epochDays: List<Long>,
    ): Map<Long, SystemDailyUsageSummary> = withContext(ioDispatcher) {
        if (epochDays.isEmpty() || !hasUsageAccess()) return@withContext emptyMap()
        val stats = usageStatsManager ?: return@withContext emptyMap()

        val zone = ZoneId.systemDefault()
        val minDay = epochDays.min()
        val dayStartMs = LocalDate.ofEpochDay(minDay).atStartOfDay(zone).toInstant().toEpochMilli()
        val queryStart = (dayStartMs - INITIAL_SEED_LOOKBACK_MS).coerceAtLeast(0L)
        val now = System.currentTimeMillis()
        val events = readReplayEvents(stats, queryStart, now)

        UsageEventsReplayEngine.replayDailySummaries(
            events = events,
            targetEpochDays = epochDays,
            nowMs = now,
            isScreenOnNow = powerManager?.isInteractive ?: false,
            launcherPackages = resolveLauncherPackages(),
            appLabelResolver = ::resolveAppLabel,
            zoneId = zone,
        )
    }

    @SuppressLint("MissingPermission")
    private fun readReplayEvents(
        stats: UsageStatsManager,
        startMs: Long,
        endMs: Long,
    ): List<ReplayUsageEvent> {
        val rawEvents = stats.queryEvents(startMs, endMs) ?: return emptyList()
        val out = ArrayList<ReplayUsageEvent>(128)
        val event = UsageEvents.Event()
        while (rawEvents.hasNextEvent()) {
            rawEvents.getNextEvent(event)
            val pkg = event.packageName ?: continue
            val kind = mapEventKind(event.eventType) ?: continue
            out += ReplayUsageEvent(
                timestampMs = event.timeStamp,
                packageName = pkg,
                className = event.className,
                kind = kind,
            )
        }
        return out
    }

    @Suppress("DEPRECATION")
    private fun mapEventKind(eventType: Int): UsageEventKind? = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && eventType == UsageEvents.Event.ACTIVITY_RESUMED ->
            UsageEventKind.RESUMED
        eventType == UsageEvents.Event.MOVE_TO_FOREGROUND ->
            UsageEventKind.RESUMED
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && eventType == UsageEvents.Event.ACTIVITY_PAUSED ->
            UsageEventKind.PAUSED
        eventType == UsageEvents.Event.MOVE_TO_BACKGROUND ->
            UsageEventKind.PAUSED
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && eventType == UsageEvents.Event.ACTIVITY_STOPPED ->
            UsageEventKind.STOPPED
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && eventType == UsageEvents.Event.SCREEN_INTERACTIVE ->
            UsageEventKind.SCREEN_ON
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && eventType == UsageEvents.Event.SCREEN_NON_INTERACTIVE ->
            UsageEventKind.SCREEN_OFF
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && eventType == UsageEvents.Event.KEYGUARD_SHOWN ->
            UsageEventKind.KEYGUARD_SHOWN
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && eventType == UsageEvents.Event.KEYGUARD_HIDDEN ->
            UsageEventKind.KEYGUARD_HIDDEN
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && eventType == UsageEvents.Event.DEVICE_SHUTDOWN ->
            UsageEventKind.SHUTDOWN
        else -> null
    }

    private fun resolveAppLabel(pkg: String): String {
        val now = SystemClock.elapsedRealtime()
        labelCache[pkg]?.takeIf { (now - it.cachedAtMs) in 0L..LABEL_CACHE_TTL_MS }?.let {
            return it.label
        }
        val resolved = runCatching {
            val appInfo = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        }.getOrElse { pkg }
        labelCache[pkg] = CachedLabel(resolved, now)
        return resolved
    }

    private fun resolveLauncherPackages(): Set<String> {
        val now = SystemClock.elapsedRealtime()
        cachedLaunchers?.takeIf { (now - it.cachedAtMs) in 0L..LAUNCHER_CACHE_TTL_MS }?.let {
            return it.packages
        }
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    homeIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrDefault(emptyList())
            .mapNotNull { it.activityInfo?.packageName }
            .toSet()
        cachedLaunchers = CachedLaunchers(resolved, now)
        return resolved
    }

    companion object {
        private const val INITIAL_SEED_LOOKBACK_MS = 12 * 3_600_000L
        private const val EVENT_OVERLAP_MARGIN_MS = 1_000L
        private const val LABEL_CACHE_TTL_MS = 6 * 3_600_000L
        private const val LAUNCHER_CACHE_TTL_MS = 15 * 60_000L
    }
}
