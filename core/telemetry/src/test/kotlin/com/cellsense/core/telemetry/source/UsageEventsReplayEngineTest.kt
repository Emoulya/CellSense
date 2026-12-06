package com.cellsense.core.telemetry.source

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class UsageEventsReplayEngineTest {

    private val zone = ZoneId.of("UTC")

    @Test
    fun `LiveCursor retains active foreground app well past 2 minutes without new resume events`() {
        val cursor = UsageEventsReplayEngine.LiveCursor()
        val t0 = LocalDate.of(2026, 12, 5).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()

        // App opened at 10:00:00
        val seedEvents = listOf(
            ReplayUsageEvent(t0, "com.zhiliaoapp.musically", "MainActivity", UsageEventKind.RESUMED),
        )
        val firstSlice = cursor.advanceAndSlice(
            events = seedEvents,
            sliceStartMs = t0,
            sliceEndMs = t0 + 60_000L,
            isScreenOnNow = true,
            launcherPackages = setOf("com.mi.android.globallauncher"),
            appLabelResolver = { it },
            zoneId = zone,
        )
        assertEquals(1, firstSlice.size)
        assertEquals("com.zhiliaoapp.musically", firstSlice.first().packageName)
        assertEquals(60_000L, firstSlice.first().durationMs)

        // 2 hours later, NO new events emitted while user continues scrolling TikTok
        val twoHoursLater = t0 + 2 * 3_600_000L
        val lateSlice = cursor.advanceAndSlice(
            events = emptyList(),
            sliceStartMs = twoHoursLater,
            sliceEndMs = twoHoursLater + 15_000L,
            isScreenOnNow = true,
            launcherPackages = setOf("com.mi.android.globallauncher"),
            appLabelResolver = { it },
            zoneId = zone,
        )
        assertEquals(1, lateSlice.size)
        assertEquals("com.zhiliaoapp.musically", lateSlice.first().packageName)
        assertEquals(15_000L, lateSlice.first().durationMs)
    }

    @Test
    fun `LiveCursor splits interval proportionally across app switch and folds launcher`() {
        val cursor = UsageEventsReplayEngine.LiveCursor()
        val base = LocalDate.of(2026, 12, 5).atTime(14, 0).atZone(zone).toInstant().toEpochMilli()

        val events = listOf(
            ReplayUsageEvent(base - 10_000L, "com.cellsense.app", "MainActivity", UsageEventKind.RESUMED),
            ReplayUsageEvent(base + 10_000L, "com.cellsense.app", "MainActivity", UsageEventKind.PAUSED),
            ReplayUsageEvent(base + 10_000L, "com.mi.android.globallauncher", "Launcher", UsageEventKind.RESUMED),
            ReplayUsageEvent(base + 12_000L, "com.mi.android.globallauncher", "Launcher", UsageEventKind.PAUSED),
            ReplayUsageEvent(base + 12_000L, "com.shinigami.scans", "ReaderActivity", UsageEventKind.RESUMED),
        )

        val slices = cursor.advanceAndSlice(
            events = events,
            sliceStartMs = base,
            sliceEndMs = base + 15_000L,
            isScreenOnNow = true,
            launcherPackages = setOf("com.mi.android.globallauncher"),
            appLabelResolver = { pkg -> pkg },
            zoneId = zone,
        )

        assertEquals(3, slices.size)
        assertEquals("com.cellsense.app", slices[0].packageName)
        assertEquals(10_000L, slices[0].durationMs)

        // Launcher duration should fall back to System & Background (packageName = null)
        assertEquals(null, slices[1].packageName)
        assertEquals(2_000L, slices[1].durationMs)

        assertEquals("com.shinigami.scans", slices[2].packageName)
        assertEquals(3_000L, slices[2].durationMs)
    }

    @Test
    fun `replayDailySummaries attributes multi-hour apps, clips midnight, and excludes launcher`() {
        val day1 = LocalDate.of(2026, 12, 4)
        val day2 = LocalDate.of(2026, 12, 5)
        val day1Midnight = day1.atStartOfDay(zone).toInstant().toEpochMilli()
        val day2Midnight = day2.atStartOfDay(zone).toInstant().toEpochMilli()

        val events = listOf(
            // Cross-midnight reading session: Dec 4 23:30 -> Dec 5 01:00 (30m on Dec 4, 60m on Dec 5)
            ReplayUsageEvent(day2Midnight - 30 * 60_000L, "com.shinigami.scans", "Reader", UsageEventKind.RESUMED),
            ReplayUsageEvent(day2Midnight + 60 * 60_000L, "com.shinigami.scans", "Reader", UsageEventKind.PAUSED),
            ReplayUsageEvent(day2Midnight + 60 * 60_000L, "com.shinigami.scans", "Reader", UsageEventKind.SCREEN_OFF),
            // Afternoon session: launcher 5m, TikTok 2h, then keyguard shown
            ReplayUsageEvent(day2Midnight + 10 * 3_600_000L, "com.mi.android.globallauncher", "Home", UsageEventKind.SCREEN_ON),
            ReplayUsageEvent(day2Midnight + 10 * 3_600_000L, "com.mi.android.globallauncher", "Home", UsageEventKind.RESUMED),
            ReplayUsageEvent(day2Midnight + 10 * 3_600_000L + 5 * 60_000L, "com.mi.android.globallauncher", "Home", UsageEventKind.PAUSED),
            ReplayUsageEvent(day2Midnight + 10 * 3_600_000L + 5 * 60_000L, "com.zhiliaoapp.musically", "Video", UsageEventKind.RESUMED),
            ReplayUsageEvent(day2Midnight + 12 * 3_600_000L + 5 * 60_000L, "android", null, UsageEventKind.KEYGUARD_SHOWN),
        )

        val nowMs = day2Midnight + 13 * 3_600_000L
        val summaries = UsageEventsReplayEngine.replayDailySummaries(
            events = events,
            targetEpochDays = listOf(day1.toEpochDay(), day2.toEpochDay()),
            nowMs = nowMs,
            isScreenOnNow = false,
            launcherPackages = setOf("com.mi.android.globallauncher"),
            appLabelResolver = { pkg ->
                when (pkg) {
                    "com.shinigami.scans" -> "Shinigami Scans"
                    "com.zhiliaoapp.musically" -> "TikTok"
                    else -> pkg
                }
            },
            zoneId = zone,
        )

        val dec4 = summaries[day1.toEpochDay()]!!
        assertEquals(30 * 60_000L, dec4.screenOnMs)
        assertEquals(1, dec4.apps.size)
        assertEquals("Shinigami Scans", dec4.apps.first().appLabel)
        assertEquals(30 * 60_000L, dec4.apps.first().foregroundMs)

        val dec5 = summaries[day2.toEpochDay()]!!
        // Total screen on = 60m + 5m launcher + 120m TikTok = 185m
        assertEquals(185 * 60_000L, dec5.screenOnMs)
        assertEquals(2, dec5.apps.size)
        assertEquals("TikTok", dec5.apps[0].appLabel)
        assertEquals(120 * 60_000L, dec5.apps[0].foregroundMs)
        assertEquals("Shinigami Scans", dec5.apps[1].appLabel)
        assertEquals(60 * 60_000L, dec5.apps[1].foregroundMs)
        assertTrue(dec5.apps.none { it.packageName == "com.mi.android.globallauncher" })
        // Strict invariant: apps + launcher + unattributed == screenOnMs
        assertEquals(
            dec5.screenOnMs,
            dec5.apps.sumOf { it.foregroundMs } + dec5.launcherScreenOnMs + dec5.unattributedScreenOnMs,
        )
    }

    @Test
    fun `LiveCursor and replayDailySummaries produce identical foreground attribution without overlap double-apply`() {
        val day = LocalDate.of(2026, 12, 6)
        val t0 = day.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        val launchers = setOf("com.mi.android.globallauncher")

        val events = listOf(
            ReplayUsageEvent(t0, "com.android.chrome", "Main", UsageEventKind.RESUMED),
            ReplayUsageEvent(t0 + 10_000L, "com.android.chrome", "Main", UsageEventKind.PAUSED),
            ReplayUsageEvent(t0 + 10_000L, "com.mi.android.globallauncher", "Home", UsageEventKind.RESUMED),
            ReplayUsageEvent(t0 + 12_000L, "com.mi.android.globallauncher", "Home", UsageEventKind.PAUSED),
            ReplayUsageEvent(t0 + 12_000L, "com.android.chrome", "Tab2", UsageEventKind.RESUMED),
            ReplayUsageEvent(t0 + 20_000L, "android", null, UsageEventKind.KEYGUARD_SHOWN),
            // Keyguard stays locked even if screen-interactive until KEYGUARD_HIDDEN
            ReplayUsageEvent(t0 + 25_000L, "android", null, UsageEventKind.SCREEN_ON),
            ReplayUsageEvent(t0 + 35_000L, "android", null, UsageEventKind.KEYGUARD_HIDDEN),
            ReplayUsageEvent(t0 + 35_000L, "com.whatsapp", "Chat", UsageEventKind.RESUMED),
            ReplayUsageEvent(t0 + 42_000L, "android", null, UsageEventKind.SCREEN_OFF),
        )

        val replay = UsageEventsReplayEngine.replayDailySummaries(
            events = events,
            targetEpochDays = listOf(day.toEpochDay()),
            nowMs = t0 + 45_000L,
            isScreenOnNow = false,
            launcherPackages = launchers,
            appLabelResolver = { it },
            zoneId = zone,
        )[day.toEpochDay()]!!

        // Simulate 1s overlapping live polls feeding 1_000ms lookback overlap on every tick!
        val cursor = UsageEventsReplayEngine.LiveCursor()
        val livePerPkg = HashMap<String, Long>()
        var liveScreenOn = 0L
        var liveLauncher = 0L
        var tickStart = t0
        while (tickStart < t0 + 45_000L) {
            val tickEnd = tickStart + 5_000L
            val windowEvents = events.filter { it.timestampMs in (tickStart - 1_000L)..tickEnd }
            val isOnNow = tickEnd < t0 + 42_000L
            val slices = cursor.advanceAndSlice(
                events = windowEvents,
                sliceStartMs = tickStart,
                sliceEndMs = tickEnd,
                isScreenOnNow = isOnNow,
                launcherPackages = launchers,
                appLabelResolver = { it },
                zoneId = zone,
            )
            for (s in slices) {
                if (s.isScreenOn) {
                    liveScreenOn += s.durationMs
                    if (s.isLauncherOrSystemOverlay) {
                        liveLauncher += s.durationMs
                    } else if (s.packageName != null) {
                        livePerPkg[s.packageName!!] = (livePerPkg[s.packageName!!] ?: 0L) + s.durationMs
                    }
                }
            }
            tickStart = tickEnd
        }

        assertEquals(18_000L, replay.apps.first { it.packageName == "com.android.chrome" }.foregroundMs)
        assertEquals(7_000L, replay.apps.first { it.packageName == "com.whatsapp" }.foregroundMs)
        // Session merging: Chrome -> Launcher (2s < 5s) -> Chrome Tab2 = 1 launch!
        assertEquals(1, replay.apps.first { it.packageName == "com.android.chrome" }.launchCount)
        assertEquals(t0 + 20_000L, replay.apps.first { it.packageName == "com.android.chrome" }.lastUsedMs)
        assertEquals(1, replay.apps.first { it.packageName == "com.whatsapp" }.launchCount)

        // Parity between LiveCursor and replayDailySummaries:
        assertEquals(replay.screenOnMs, liveScreenOn)
        assertEquals(replay.launcherScreenOnMs, liveLauncher)
        assertEquals(18_000L, livePerPkg["com.android.chrome"])
        assertEquals(7_000L, livePerPkg["com.whatsapp"])
    }
}
