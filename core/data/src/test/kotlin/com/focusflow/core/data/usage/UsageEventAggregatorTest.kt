package com.focusflow.core.data.usage

import org.junit.Assert.assertEquals
import org.junit.Test

class UsageEventAggregatorTest {

    @Test
    fun aggregateWindow_clampsIntervalsStrictlyWithinDayBoundaries_andCountsLaunches() {
        val dayStart = 100_000L
        val dayEnd = 200_000L

        val events = listOf(
            UsageEventRecord("com.social.app", dayStart + 10_000L, AppEventKind.RESUMED),
            UsageEventRecord("com.social.app", dayStart + 25_000L, AppEventKind.PAUSED), // 15_000ms
            UsageEventRecord("com.social.app", dayStart + 40_000L, AppEventKind.RESUMED),
            UsageEventRecord("com.social.app", dayEnd + 30_000L, AppEventKind.PAUSED),   // clamped to dayEnd -> 60_000ms
            UsageEventRecord(null, dayStart + 5_000L, AppEventKind.SCREEN_INTERACTIVE),
            UsageEventRecord(null, dayStart + 5_500L, AppEventKind.KEYGUARD_HIDDEN),
        )

        val result = UsageEventAggregator.aggregateWindow(events, dayStart, dayEnd)

        val social = result.packages["com.social.app"]!!
        assertEquals(75_000L, social.foregroundMs)
        assertEquals(2, social.launchCount)
        assertEquals(1, result.unlockCount)
    }

    @Test
    fun aggregateWindow_handlesPreMidnightOpenSessionAcrossStartBoundary() {
        val dayStart = 100_000L
        val dayEnd = 200_000L

        val events = listOf(
            // App opened before midnight and closed 12s after midnight
            UsageEventRecord("com.video.app", dayStart + 12_000L, AppEventKind.PAUSED),
        )

        val result = UsageEventAggregator.aggregateWindow(events, dayStart, dayEnd)
        assertEquals(12_000L, result.packages["com.video.app"]?.foregroundMs)
    }
}
