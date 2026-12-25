package com.focusflow.core.domain.blocking

import com.focusflow.core.domain.blocking.model.BlockSchedule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockScheduleTest {

    @Test
    fun sameDaySchedule_matchesExactHalfOpenIntervalOnly() {
        val schedule = BlockSchedule(
            id = "work",
            name = "Work Hours",
            daysOfWeek = setOf(1, 3, 5),
            startMinuteOfDay = 9 * 60,
            endMinuteOfDay = 17 * 60,
            packageNames = setOf("com.example.social"),
        )

        assertTrue(schedule.isActiveAt(dayOfWeek = 1, minuteOfDay = 9 * 60))
        assertTrue(schedule.isActiveAt(dayOfWeek = 3, minuteOfDay = 12 * 60))
        assertFalse(schedule.isActiveAt(dayOfWeek = 1, minuteOfDay = 17 * 60))
        assertFalse(schedule.isActiveAt(dayOfWeek = 2, minuteOfDay = 12 * 60))
    }

    @Test
    fun crossMidnightSchedule_handlesPreviousDayCarryoverIntoSaturdayMorningCorrectly() {
        // Weeknights Mon..Fri 22:00 -> 07:00
        val bedtime = BlockSchedule(
            id = "bedtime",
            name = "Sleep",
            daysOfWeek = setOf(1, 2, 3, 4, 5),
            startMinuteOfDay = 22 * 60,
            endMinuteOfDay = 7 * 60,
            packageNames = setOf("com.example.social"),
        )

        // Friday night 23:00 -> active
        assertTrue(bedtime.isActiveAt(dayOfWeek = 5, minuteOfDay = 23 * 60))
        // Saturday 02:00 -> Friday's sleep schedule carries past midnight even though 6 is not in daysOfWeek
        assertTrue(bedtime.isActiveAt(dayOfWeek = 6, minuteOfDay = 2 * 60))
        // Saturday 07:00 -> ended
        assertFalse(bedtime.isActiveAt(dayOfWeek = 6, minuteOfDay = 7 * 60))
        // Saturday 23:00 -> Saturday evening not scheduled
        assertFalse(bedtime.isActiveAt(dayOfWeek = 6, minuteOfDay = 23 * 60))
        // Monday 02:00 -> Sunday evening (7) wasn't scheduled, so Monday pre-dawn should NOT be blocked
        assertFalse(bedtime.isActiveAt(dayOfWeek = 1, minuteOfDay = 2 * 60))
        // Sunday night 23:00 -> Monday 02:00 if Sunday IS scheduled (wrap 7 -> 1)
        val sundayNight = bedtime.copy(daysOfWeek = setOf(7))
        assertTrue(sundayNight.isActiveAt(dayOfWeek = 1, minuteOfDay = 2 * 60))
    }

    @Test
    fun disabledOrInvalidBounds_returnsFalse() {
        val schedule = BlockSchedule(
            id = "invalid",
            name = "Bad",
            daysOfWeek = setOf(1),
            startMinuteOfDay = -5,
            endMinuteOfDay = 60,
            packageNames = setOf("com.example.app"),
        )
        assertFalse(schedule.isActiveAt(1, 30))
        assertFalse(schedule.copy(startMinuteOfDay = 60, isEnabled = false).isActiveAt(1, 60))
    }
}
