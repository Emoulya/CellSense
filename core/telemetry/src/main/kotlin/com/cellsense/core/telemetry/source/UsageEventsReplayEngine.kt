package com.cellsense.core.telemetry.source

import com.cellsense.core.model.ForegroundUsageSlice
import com.cellsense.core.model.SystemAppForegroundUsage
import com.cellsense.core.model.SystemDailyUsageSummary
import java.time.Instant
import java.time.ZoneId

internal enum class UsageEventKind {
    RESUMED,
    PAUSED,
    STOPPED,
    SCREEN_ON,
    SCREEN_OFF,
    KEYGUARD_SHOWN,
    KEYGUARD_HIDDEN,
    SHUTDOWN,
}

internal data class ReplayUsageEvent(
    val timestampMs: Long,
    val packageName: String,
    val className: String?,
    val kind: UsageEventKind,
)

/**
 * Pure deterministic event-replay engine for Android UsageEvents.
 * Guarantees parity between [LiveCursor] (interval attribution) and [replayDailySummaries]
 * (daily audit replay) through a single shared [ReplayStateTracker].
 */
internal object UsageEventsReplayEngine {

    const val SESSION_MERGE_GAP_MS: Long = 5_000L
    const val MAX_EMPTY_INTERACTIVE_GAP_MS: Long = 300_000L

    private val SYSTEM_OVERLAY_PACKAGES = setOf(
        "com.android.systemui",
        "android",
    )

    fun isSystemOverlayPackage(
        packageName: String,
        launcherPackages: Set<String>,
    ): Boolean = packageName in SYSTEM_OVERLAY_PACKAGES || packageName in launcherPackages

    internal class ReplayStateTracker(
        initialScreenInteractive: Boolean = true,
    ) {
        private val activeStack = ArrayList<Pair<String, String>>()
        var isScreenInteractive: Boolean = initialScreenInteractive
            private set
        var isKeyguardLocked: Boolean = false
            private set

        val currentForegroundPackage: String?
            get() = if (isScreenInteractive && !isKeyguardLocked) activeStack.lastOrNull()?.second else null

        val isInteractiveUnlocked: Boolean
            get() = isScreenInteractive && !isKeyguardLocked

        fun forceScreenInteractive(interactive: Boolean) {
            isScreenInteractive = interactive
            if (!interactive) {
                activeStack.clear()
            }
        }

        fun applyEvent(ev: ReplayUsageEvent) {
            val key = componentKey(ev.packageName, ev.className)
            when (ev.kind) {
                UsageEventKind.RESUMED -> {
                    activeStack.removeAll { it.first == key }
                    activeStack.add(key to ev.packageName)
                    isScreenInteractive = true
                    isKeyguardLocked = false
                }
                UsageEventKind.PAUSED, UsageEventKind.STOPPED -> {
                    if (ev.className.isNullOrBlank()) {
                        activeStack.removeAll { it.second == ev.packageName }
                    } else {
                        activeStack.removeAll { it.first == key }
                    }
                }
                UsageEventKind.SCREEN_ON -> {
                    isScreenInteractive = true
                }
                UsageEventKind.SCREEN_OFF -> {
                    isScreenInteractive = false
                    activeStack.clear()
                }
                UsageEventKind.KEYGUARD_SHOWN -> {
                    isKeyguardLocked = true
                    activeStack.clear()
                }
                UsageEventKind.KEYGUARD_HIDDEN -> {
                    isKeyguardLocked = false
                    isScreenInteractive = true
                }
                UsageEventKind.SHUTDOWN -> {
                    isScreenInteractive = false
                    activeStack.clear()
                }
            }
        }
    }

    /**
     * Stateful cursor tracking active resumed components across continuous service intervals.
     * Deduplicates overlap-window events via timestamp + intra-millisecond watermark so events
     * are never re-applied on subsequent ticks.
     */
    class LiveCursor {
        private val tracker = ReplayStateTracker(initialScreenInteractive = false)
        private var initialized = false
        private var lastEventTimestampMs: Long = 0L
        private val eventsAtMaxTimestamp = HashSet<ReplayUsageEvent>()

        val lastProcessedTimestampMs: Long
            get() = lastEventTimestampMs

        val currentForegroundPackage: String?
            get() = tracker.currentForegroundPackage

        fun advanceAndSlice(
            events: List<ReplayUsageEvent>,
            sliceStartMs: Long,
            sliceEndMs: Long,
            isScreenOnNow: Boolean,
            launcherPackages: Set<String>,
            appLabelResolver: (String) -> String,
            isDrainMeasured: Boolean = true,
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): List<ForegroundUsageSlice> {
            if (sliceEndMs <= sliceStartMs) return emptyList()

            val ordered = events.sortedBy { it.timestampMs }
            if (!initialized) {
                initialized = true
                tracker.forceScreenInteractive(isScreenOnNow)
            }

            var sawScreenEventInWindow = false
            for (ev in ordered) {
                if (ev.timestampMs < sliceStartMs && isUnseenEvent(ev)) {
                    tracker.applyEvent(ev)
                    markSeen(ev)
                }
            }

            val result = ArrayList<ForegroundUsageSlice>(4)
            var cursorMs = sliceStartMs

            for (ev in ordered) {
                if (ev.timestampMs !in sliceStartMs..sliceEndMs) continue
                if (!isUnseenEvent(ev)) continue
                if (ev.kind == UsageEventKind.SCREEN_ON || ev.kind == UsageEventKind.SCREEN_OFF ||
                    ev.kind == UsageEventKind.KEYGUARD_SHOWN || ev.kind == UsageEventKind.KEYGUARD_HIDDEN
                ) {
                    sawScreenEventInWindow = true
                }
                if (ev.timestampMs > cursorMs) {
                    result += emitCurrentSlice(
                        startMs = cursorMs,
                        endMs = ev.timestampMs,
                        launcherPackages = launcherPackages,
                        appLabelResolver = appLabelResolver,
                        isDrainMeasured = isDrainMeasured,
                        zoneId = zoneId,
                    )
                    cursorMs = ev.timestampMs
                }
                tracker.applyEvent(ev)
                markSeen(ev)
            }

            // Reconcile missed screen-off/screen-on only when no explicit lifecycle event captured it.
            if (!sawScreenEventInWindow && !tracker.isKeyguardLocked && tracker.isScreenInteractive != isScreenOnNow) {
                if (!isScreenOnNow) {
                    tracker.forceScreenInteractive(false)
                } else if (cursorMs == sliceStartMs) {
                    tracker.forceScreenInteractive(true)
                }
            }

            if (sliceEndMs > cursorMs) {
                result += emitCurrentSlice(
                    startMs = cursorMs,
                    endMs = sliceEndMs,
                    launcherPackages = launcherPackages,
                    appLabelResolver = appLabelResolver,
                    isDrainMeasured = isDrainMeasured,
                    zoneId = zoneId,
                )
            }

            if (sliceEndMs > lastEventTimestampMs) {
                lastEventTimestampMs = sliceEndMs
                eventsAtMaxTimestamp.clear()
            }
            return result
        }

        private fun isUnseenEvent(ev: ReplayUsageEvent): Boolean =
            ev.timestampMs > lastEventTimestampMs ||
                (ev.timestampMs == lastEventTimestampMs && ev !in eventsAtMaxTimestamp)

        private fun markSeen(ev: ReplayUsageEvent) {
            if (ev.timestampMs > lastEventTimestampMs) {
                lastEventTimestampMs = ev.timestampMs
                eventsAtMaxTimestamp.clear()
                eventsAtMaxTimestamp.add(ev)
            } else if (ev.timestampMs == lastEventTimestampMs) {
                eventsAtMaxTimestamp.add(ev)
            }
        }

        private fun emitCurrentSlice(
            startMs: Long,
            endMs: Long,
            launcherPackages: Set<String>,
            appLabelResolver: (String) -> String,
            isDrainMeasured: Boolean,
            zoneId: ZoneId,
        ): List<ForegroundUsageSlice> {
            val dur = endMs - startMs
            if (dur <= 0L) return emptyList()
            if (!tracker.isInteractiveUnlocked) {
                return splitByMidnight(
                    startMs = startMs,
                    endMs = endMs,
                    packageName = null,
                    appLabel = null,
                    isScreenOn = false,
                    isDrainMeasured = isDrainMeasured,
                    isLauncherOrSystemOverlay = false,
                    zoneId = zoneId,
                )
            }

            val rawPkg = tracker.currentForegroundPackage
            if (rawPkg == null) {
                val countsAsScreenOn = dur <= MAX_EMPTY_INTERACTIVE_GAP_MS
                return splitByMidnight(
                    startMs = startMs,
                    endMs = endMs,
                    packageName = null,
                    appLabel = null,
                    isScreenOn = countsAsScreenOn,
                    isDrainMeasured = isDrainMeasured,
                    isLauncherOrSystemOverlay = countsAsScreenOn,
                    zoneId = zoneId,
                )
            }
            if (isSystemOverlayPackage(rawPkg, launcherPackages)) {
                return splitByMidnight(
                    startMs = startMs,
                    endMs = endMs,
                    packageName = null,
                    appLabel = null,
                    isScreenOn = true,
                    isDrainMeasured = isDrainMeasured,
                    isLauncherOrSystemOverlay = true,
                    zoneId = zoneId,
                )
            }
            return splitByMidnight(
                startMs = startMs,
                endMs = endMs,
                packageName = rawPkg,
                appLabel = appLabelResolver(rawPkg),
                isScreenOn = true,
                isDrainMeasured = isDrainMeasured,
                isLauncherOrSystemOverlay = false,
                zoneId = zoneId,
            )
        }
    }

    /**
     * Replays UsageEvents over [windowStartMs..nowMs] to compute accurate per-day total screen-on
     * time, launcher/unattributed time, per-app foreground durations, session counts, and last used timestamps.
     *
     * Invariant for every day with replay coverage:
     * screenOnMs == apps.sumOf { it.foregroundMs } + launcherScreenOnMs + unattributedScreenOnMs
     */
    fun replayDailySummaries(
        events: List<ReplayUsageEvent>,
        targetEpochDays: List<Long>,
        nowMs: Long,
        isScreenOnNow: Boolean,
        launcherPackages: Set<String>,
        appLabelResolver: (String) -> String,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Map<Long, SystemDailyUsageSummary> {
        if (targetEpochDays.isEmpty()) return emptyMap()
        val targetSet = targetEpochDays.toSet()
        val minEpochDay = targetEpochDays.min()
        val windowStartMs = java.time.LocalDate.ofEpochDay(minEpochDay)
            .atStartOfDay(zoneId)
            .toInstant()
            .toEpochMilli()

        val ordered = events.sortedBy { it.timestampMs }
        val tracker = ReplayStateTracker(initialScreenInteractive = false)

        val perDayScreenOnMs = HashMap<Long, Long>()
        val perDayLauncherMs = HashMap<Long, Long>()
        val perDayUnattributedMs = HashMap<Long, Long>()
        val perDayAppMs = HashMap<Long, MutableMap<String, Long>>()
        val perDayLaunchCount = HashMap<Long, MutableMap<String, Int>>()
        val perDayLastUsedMs = HashMap<Long, MutableMap<String, Long>>()

        var openSessionPkg: String? = null
        var openSessionEndMs = 0L

        fun recordSegment(startMs: Long, endMs: Long, pkg: String?) {
            val clampedStart = maxOf(startMs, windowStartMs)
            val clampedEnd = minOf(endMs, nowMs)
            if (clampedEnd <= clampedStart) return

            val isUserApp = pkg != null && !isSystemOverlayPackage(pkg, launcherPackages)
            if (isUserApp) {
                val startDay = Instant.ofEpochMilli(clampedStart).atZone(zoneId).toLocalDate().toEpochDay()
                val isNewSession = pkg != openSessionPkg ||
                    (clampedStart - openSessionEndMs) > SESSION_MERGE_GAP_MS
                if (isNewSession && startDay in targetSet) {
                    val countMap = perDayLaunchCount.getOrPut(startDay) { HashMap() }
                    countMap[pkg] = (countMap[pkg] ?: 0) + 1
                }
                openSessionPkg = pkg
                openSessionEndMs = clampedEnd
            }

            val daySlices = splitByMidnight(
                startMs = clampedStart,
                endMs = clampedEnd,
                packageName = pkg,
                appLabel = null,
                isScreenOn = true,
                zoneId = zoneId,
            )
            var sliceCursor = clampedStart
            for (slice in daySlices) {
                val sliceEnd = sliceCursor + slice.durationMs
                sliceCursor = sliceEnd
                if (slice.epochDay !in targetSet) continue

                val addMs = slice.durationMs
                perDayScreenOnMs[slice.epochDay] = (perDayScreenOnMs[slice.epochDay] ?: 0L) + addMs

                when {
                    pkg == null -> {
                        perDayUnattributedMs[slice.epochDay] = (perDayUnattributedMs[slice.epochDay] ?: 0L) + addMs
                    }
                    isSystemOverlayPackage(pkg, launcherPackages) -> {
                        perDayLauncherMs[slice.epochDay] = (perDayLauncherMs[slice.epochDay] ?: 0L) + addMs
                    }
                    else -> {
                        val dayMap = perDayAppMs.getOrPut(slice.epochDay) { HashMap() }
                        dayMap[pkg] = (dayMap[pkg] ?: 0L) + addMs
                        val lastMap = perDayLastUsedMs.getOrPut(slice.epochDay) { HashMap() }
                        lastMap[pkg] = maxOf(lastMap[pkg] ?: 0L, sliceEnd)
                    }
                }
            }
        }

        fun closeOpenSessionIfScreenLockedOrOff(kind: UsageEventKind) {
            if (kind == UsageEventKind.SCREEN_OFF || kind == UsageEventKind.KEYGUARD_SHOWN || kind == UsageEventKind.SHUTDOWN) {
                openSessionPkg = null
                openSessionEndMs = 0L
            }
        }

        var prevTimestamp = Long.MIN_VALUE
        for (ev in ordered) {
            if (ev.timestampMs > nowMs) break
            if (prevTimestamp != Long.MIN_VALUE && ev.timestampMs > prevTimestamp) {
                val activePkg = tracker.currentForegroundPackage
                if (tracker.isInteractiveUnlocked && activePkg != null) {
                    recordSegment(prevTimestamp, ev.timestampMs, activePkg)
                } else if (tracker.isInteractiveUnlocked) {
                    val gapMs = ev.timestampMs - prevTimestamp
                    if (gapMs <= MAX_EMPTY_INTERACTIVE_GAP_MS) {
                        recordSegment(prevTimestamp, ev.timestampMs, null)
                    }
                }
            }
            prevTimestamp = ev.timestampMs
            tracker.applyEvent(ev)
            closeOpenSessionIfScreenLockedOrOff(ev.kind)
        }

        if (isScreenOnNow && !tracker.isKeyguardLocked && prevTimestamp != Long.MIN_VALUE && nowMs > prevTimestamp) {
            val activePkg = tracker.currentForegroundPackage
            if (activePkg != null) {
                recordSegment(prevTimestamp, nowMs, activePkg)
            } else if ((nowMs - prevTimestamp) <= MAX_EMPTY_INTERACTIVE_GAP_MS) {
                recordSegment(prevTimestamp, nowMs, null)
            }
        }

        val lastTs = ordered.lastOrNull { it.timestampMs <= nowMs }?.timestampMs ?: nowMs

        return targetEpochDays.associateWith { epochDay ->
            val appMap = perDayAppMs[epochDay].orEmpty()
            val launchMap = perDayLaunchCount[epochDay].orEmpty()
            val lastUsedMap = perDayLastUsedMs[epochDay].orEmpty()
            val apps = appMap.entries
                .filter { it.value > 0L }
                .map { (pkg, ms) ->
                    SystemAppForegroundUsage(
                        packageName = pkg,
                        appLabel = appLabelResolver(pkg),
                        foregroundMs = ms,
                        launchCount = launchMap[pkg] ?: 0,
                        lastUsedMs = lastUsedMap[pkg],
                    )
                }
                .sortedByDescending { it.foregroundMs }
            SystemDailyUsageSummary(
                epochDay = epochDay,
                screenOnMs = perDayScreenOnMs[epochDay] ?: 0L,
                apps = apps,
                launcherScreenOnMs = perDayLauncherMs[epochDay] ?: 0L,
                unattributedScreenOnMs = perDayUnattributedMs[epochDay] ?: 0L,
                lastEventTimestampMs = lastTs,
            )
        }
    }

    internal fun splitByMidnight(
        startMs: Long,
        endMs: Long,
        packageName: String?,
        appLabel: String?,
        isScreenOn: Boolean,
        isDrainMeasured: Boolean = true,
        isLauncherOrSystemOverlay: Boolean = false,
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<ForegroundUsageSlice> {
        if (endMs <= startMs) return emptyList()
        val slices = ArrayList<ForegroundUsageSlice>(2)
        var cursor = startMs
        while (cursor < endMs) {
            val date = Instant.ofEpochMilli(cursor).atZone(zoneId).toLocalDate()
            val nextMidnightMs = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
            val sliceEnd = minOf(endMs, nextMidnightMs)
            val dur = sliceEnd - cursor
            if (dur > 0L) {
                slices += ForegroundUsageSlice(
                    epochDay = date.toEpochDay(),
                    packageName = packageName,
                    appLabel = appLabel,
                    durationMs = dur,
                    isScreenOn = isScreenOn,
                    isDrainMeasured = isDrainMeasured,
                    isLauncherOrSystemOverlay = isLauncherOrSystemOverlay,
                )
            }
            cursor = sliceEnd
        }
        return slices
    }

    private fun componentKey(packageName: String, className: String?): String =
        if (className.isNullOrBlank()) packageName else "$packageName/$className"
}
