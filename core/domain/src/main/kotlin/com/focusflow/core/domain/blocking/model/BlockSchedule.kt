package com.focusflow.core.domain.blocking.model

private const val FIRST_DAY_OF_WEEK = 1
private const val LAST_DAY_OF_WEEK = 7
private const val MAX_MINUTE_OF_DAY = 1439

/**
 * Time schedule defining recurring intervals when target apps are restricted.
 *
 * @property id Unique identifier.
 * @property name User-friendly label (e.g. "Work Hours", "Bedtime").
 * @property daysOfWeek Set of active DayOfWeek integers (1 = Monday, 7 = Sunday per java.time).
 * @property startMinuteOfDay Minute of day (0 to 1439).
 * @property endMinuteOfDay Minute of day (0 to 1439). Supports crossing midnight (e.g. 22:00 to 07:00).
 * @property packageNames Set of apps subject to this schedule.
 * @property isEnabled Whether this schedule is active.
 */
data class BlockSchedule(
    val id: String,
    val name: String,
    val daysOfWeek: Set<Int>,
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val packageNames: Set<String>,
    val isEnabled: Boolean = true,
) {
    /**
     * Checks if this schedule is currently active for the given day of week and minute.
     * For intervals crossing midnight (start > end), post-midnight minutes [0, end) belong to the
     * schedule that started on the previous calendar day.
     */
    fun isActiveAt(dayOfWeek: Int, minuteOfDay: Int): Boolean {
        if (!isEnabled) return false
        if (dayOfWeek !in FIRST_DAY_OF_WEEK..LAST_DAY_OF_WEEK) return false
        if (minuteOfDay !in 0..MAX_MINUTE_OF_DAY) return false
        if (startMinuteOfDay !in 0..MAX_MINUTE_OF_DAY || endMinuteOfDay !in 0..MAX_MINUTE_OF_DAY) return false

        return when {
            startMinuteOfDay == endMinuteOfDay -> false
            startMinuteOfDay < endMinuteOfDay -> {
                daysOfWeek.contains(dayOfWeek) && minuteOfDay in startMinuteOfDay until endMinuteOfDay
            }
            else -> {
                val previousDay = if (dayOfWeek == FIRST_DAY_OF_WEEK) LAST_DAY_OF_WEEK else dayOfWeek - 1
                (daysOfWeek.contains(dayOfWeek) && minuteOfDay >= startMinuteOfDay) ||
                    (daysOfWeek.contains(previousDay) && minuteOfDay < endMinuteOfDay)
            }
        }
    }
}
