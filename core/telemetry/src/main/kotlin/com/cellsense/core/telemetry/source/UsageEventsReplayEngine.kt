package com.cellsense.core.telemetry.source

import com.cellsense.core.model.ForegroundUsageSlice
import com.cellsense.core.model.SystemAppForegroundUsage
import com.cellsense.core.model.SystemDailyUsageSummary
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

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
 * Resolves two major attribution bugs:
 * 1) Avoids arbitrary short-lookback cutoffs (e.g. 2 min) by keeping active foreground stack
 *    continuous across long reading/video sessions until paused, stopped, locked, or screen-off.
 * 2) Splits intervals cleanly across actual event timestamps and local midnight boundaries.
 */
internal object UsageEventsReplayEngine {

    private val SYSTEM_OVERLAY_PACKAGES = setOf(
        "com.android.systemui",
        "android",
    )

    fun isSystemOverlayPackage(
        packageName: String,
        launcherPackages: Set<String>,
    ): Boolean = packageName in SYSTEM_OVERLAY_PACKAGES || packageName in launcherPackages

    /**
     * Stateful cursor tracking active resumed components across continuous service intervals.
     */
    class LiveCursor {
        private val activeStack = ArrayList<Pair<String, String>>() // componentKey -> packageName
        private var lastEventTimestampMs: Long = 0L
        private var isScreenInteractive: Boolean = true
        private var isKeyguardLocked: Boolean = false

        val lastProcessedTimestampMs: Long
            get() = lastEventTimestampMs

        val currentForegroundPackage: String?
            get() = if (isScreenInteractive && !isKeyguardLocked) activeStack.lastOrNull()?.second else null

        fun advanceAndSlice(
            events: List<ReplayUsageEvent>,
            sliceStartMs: Long,
            sliceEndMs: Long,
            isScreenOnNow: Boolean,
            launcherPackages: Set<String>,
            appLabelResolver: (String) -> String,
            zoneId: ZoneId = ZoneId.systemDefault(),
        ): List<ForegroundUsageSlice> {
            if (sliceEndMs <= sliceStartMs) return emptyList()

            val ordered = events.sortedBy { it.timestampMs }
            for (ev in ordered) {
                if (ev.timestampMs < sliceStartMs) {
                    applyEvent(ev)
                    if (ev.timestampMs > lastEventTimestampMs) {
                        lastEventTimestampMs = ev.timestampMs
                    }
                }
            }

            if (!isScreenOnNow) {
                // Ensure active stack isn't falsely treated as screen-on across missed events.
                activeStack.clear()
                isScreenInteractive = false
                for (ev in ordered) {
                    if (ev.timestampMs in sliceStartMs..sliceEndMs) {
                        applyEvent(ev)
                        if (ev.timestampMs > lastEventTimestampMs) {
                            lastEventTimestampMs = ev.timestampMs
                        }
                    }
                }
                return splitByMidnight(
                    startMs = sliceStartMs,
                    endMs = sliceEndMs,
                    packageName = null,
                    appLabel = null,
                    isScreenOn = false,
                    zoneId = zoneId,
                )
            }

            // Screen is currently interactive; reconcile if previous SCREEN_OFF missed wakeup event.
            isScreenInteractive = true
            isKeyguardLocked = false

            val result = mutableListOf<ForegroundUsageSlice>()
            var cursorMs = sliceStartMs

            for (ev in ordered) {
                if (ev.timestampMs !in sliceStartMs..sliceEndMs) continue
                if (ev.timestampMs > cursorMs) {
                    val pkg = currentAttributedPackage(launcherPackages)
                    result += splitByMidnight(
                        startMs = cursorMs,
                        endMs = ev.timestampMs,
                        packageName = pkg,
                        appLabel = pkg?.let(appLabelResolver),
                        isScreenOn = true,
                        zoneId = zoneId,
                    )
                    cursorMs = ev.timestampMs
                }
                applyEvent(ev)
                if (ev.timestampMs > lastEventTimestampMs) {
                    lastEventTimestampMs = ev.timestampMs
                }
            }

            if (sliceEndMs > cursorMs) {
                val pkg = currentAttributedPackage(launcherPackages)
                result += splitByMidnight(
                    startMs = cursorMs,
                    endMs = sliceEndMs,
                    packageName = pkg,
                    appLabel = pkg?.let(appLabelResolver),
                    isScreenOn = true,
                    zoneId = zoneId,
                )
            }
            if (sliceEndMs > lastEventTimestampMs) {
                lastEventTimestampMs = sliceEndMs
            }
            return result
        }

        private fun currentAttributedPackage(launcherPackages: Set<String>): String? {
            val raw = currentForegroundPackage ?: return null
            return if (isSystemOverlayPackage(raw, launcherPackages)) null else raw
        }

        private fun applyEvent(ev: ReplayUsageEvent) {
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
     * Replays UsageEvents over [windowStartMs..nowMs] to compute accurate per-day total screen-on
     * time and per-app foreground time clipped cleanly at local-timezone midnight boundaries.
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
        val windowStartMs = Instant.ofEpochMilli(0L)
            .let {
                java.time.LocalDate.ofEpochDay(minEpochDay)
                    .atStartOfDay(zoneId)
                    .toInstant()
                    .toEpochMilli()
            }

        val ordered = events.sortedBy { it.timestampMs }
        val activeStack = ArrayList<Pair<String, String>>()
        var screenOn = false
        var keyguardLocked = false

        val perDayScreenOnMs = HashMap<Long, Long>()
        val perDayAppMs = HashMap<Long, MutableMap<String, Long>>()

        fun recordSegment(startMs: Long, endMs: Long, pkg: String?) {
            val clampedStart = maxOf(startMs, windowStartMs)
            val clampedEnd = minOf(endMs, nowMs)
            if (clampedEnd <= clampedStart) return

            val daySlices = splitByMidnight(
                startMs = clampedStart,
                endMs = clampedEnd,
                packageName = pkg,
                appLabel = null,
                isScreenOn = true,
                zoneId = zoneId,
            )
            for (slice in daySlices) {
                if (slice.epochDay !in targetSet) continue
                val addMs = slice.durationMs
                val attributedPkg = slice.packageName
                if (attributedPkg != null && isSystemOverlayPackage(attributedPkg, launcherPackages)) {
                    // Launcher & SystemUI do not belong in user app activity list; count interactive screen time only.
                    perDayScreenOnMs[slice.epochDay] = (perDayScreenOnMs[slice.epochDay] ?: 0L) + addMs
                } else {
                    perDayScreenOnMs[slice.epochDay] = (perDayScreenOnMs[slice.epochDay] ?: 0L) + addMs
                    if (attributedPkg != null) {
                        val dayMap = perDayAppMs.getOrPut(slice.epochDay) { HashMap() }
                        dayMap[attributedPkg] = (dayMap[attributedPkg] ?: 0L) + addMs
                    }
                }
            }
        }

        var prevTimestamp = Long.MIN_VALUE
        for (ev in ordered) {
            if (ev.timestampMs > nowMs) break
            if (prevTimestamp != Long.MIN_VALUE && ev.timestampMs > prevTimestamp) {
                val activePkg = activeStack.lastOrNull()?.second
                val shouldCount = screenOn && !keyguardLocked && activePkg != null
                if (shouldCount) {
                    recordSegment(prevTimestamp, ev.timestampMs, activePkg)
                } else if (screenOn && !keyguardLocked) {
                    // Screen interactive on home screen / transition; record only short (<5m) gaps cleanly
                    val gapMs = ev.timestampMs - prevTimestamp
                    if (gapMs <= 300_000L) {
                        recordSegment(prevTimestamp, ev.timestampMs, null)
                    }
                }
            }
            prevTimestamp = ev.timestampMs

            val key = componentKey(ev.packageName, ev.className)
            when (ev.kind) {
                UsageEventKind.RESUMED -> {
                    activeStack.removeAll { it.first == key }
                    activeStack.add(key to ev.packageName)
                    screenOn = true
                    keyguardLocked = false
                }
                UsageEventKind.PAUSED, UsageEventKind.STOPPED -> {
                    if (ev.className.isNullOrBlank()) {
                        activeStack.removeAll { it.second == ev.packageName }
                    } else {
                        activeStack.removeAll { it.first == key }
                    }
                }
                UsageEventKind.SCREEN_ON -> screenOn = true
                UsageEventKind.SCREEN_OFF -> {
                    screenOn = false
                    activeStack.clear()
                }
                UsageEventKind.KEYGUARD_SHOWN -> {
                    keyguardLocked = true
                    activeStack.clear()
                }
                UsageEventKind.KEYGUARD_HIDDEN -> {
                    keyguardLocked = false
                    screenOn = true
                }
                UsageEventKind.SHUTDOWN -> {
                    screenOn = false
                    activeStack.clear()
                }
            }
        }

        if (isScreenOnNow && !keyguardLocked && prevTimestamp != Long.MIN_VALUE && nowMs > prevTimestamp) {
            val activePkg = activeStack.lastOrNull()?.second
            if (activePkg != null) {
                recordSegment(prevTimestamp, nowMs, activePkg)
            }
        }

        return targetEpochDays.associateWith { epochDay ->
            val appMap = perDayAppMs[epochDay].orEmpty()
            val apps = appMap.entries
                .filter { it.value > 0L }
                .map { (pkg, ms) ->
                    SystemAppForegroundUsage(
                        packageName = pkg,
                        appLabel = appLabelResolver(pkg),
                        foregroundMs = ms,
                    )
                }
                .sortedByDescending { it.foregroundMs }
            SystemDailyUsageSummary(
                epochDay = epochDay,
                screenOnMs = perDayScreenOnMs[epochDay] ?: 0L,
                apps = apps,
            )
        }
    }

    internal fun splitByMidnight(
        startMs: Long,
        endMs: Long,
        packageName: String?,
        appLabel: String?,
        isScreenOn: Boolean,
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
                )
            }
            cursor = sliceEnd
        }
        return slices
    }

    private fun componentKey(packageName: String, className: String?): String =
        if (className.isNullOrBlank()) packageName else "$packageName/$className"
}
