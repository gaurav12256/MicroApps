package com.periodicalarm.core.model

/**
 * Domain model representing a periodic alarm.
 *
 * ### Gap semantics
 * [gapDays] is the number of days to skip between ring days — NOT the interval.
 *
 *   gapDays = 0  →  rings every day (no days skipped)
 *   gapDays = 1  →  rings every 2nd day (skip 1 day between rings)
 *   gapDays = 2  →  rings every 3rd day (skip 2 days between rings)
 *
 * ### Times per day
 * On each ring day the alarm fires once for every entry in [times] — so a user can be
 * reminded up to [AlarmConstants.MAX_TIMES_PER_DAY] times a day, each at its own time.
 * Every entry is scheduled independently but all of them share the same gap cycle, so
 * they always land on the same set of dates.
 *
 * @property id                 Unique identifier (0 = not yet persisted).
 * @property label              User-defined reminder message shown in notifications.
 * @property times              One to [AlarmConstants.MAX_TIMES_PER_DAY] times of day.
 * @property gapDays            Number of days to skip between ring days (0 = daily).
 * @property startDateEpochDay  The start date as a LocalDate epoch-day (days since 1970-01-01).
 * @property isEnabled          Whether the alarm is currently active.
 * @property nextAlarmTime      Epoch milliseconds of the earliest upcoming fire time.
 */
data class Alarm(
    val id: Long = 0L,
    val label: String = "",
    val times: List<AlarmTime> = listOf(AlarmTime(8, 0)),
    val gapDays: Int = 0,
    val startDateEpochDay: Long = java.time.LocalDate.now().toEpochDay(),
    val isEnabled: Boolean = true,
    val nextAlarmTime: Long = 0L,
) {

    /**
     * The times this alarm actually rings at: de-duplicated, chronological and capped.
     *
     * Slot indexes used for scheduling refer to positions in THIS list, so the ordering
     * must stay stable between scheduling and cancelling. Always go through this property
     * rather than [times] directly.
     */
    val ringTimes: List<AlarmTime>
        get() = times.distinctBy { it.minutesOfDay }
            .sorted()
            .take(AlarmConstants.MAX_TIMES_PER_DAY)
            .ifEmpty { listOf(AlarmTime(8, 0)) }

    /** How many times a day this alarm rings (1, 2 or 3). */
    val timesPerDay: Int get() = ringTimes.size
}
