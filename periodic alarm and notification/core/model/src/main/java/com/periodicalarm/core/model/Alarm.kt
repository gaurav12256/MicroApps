package com.periodicalarm.core.model

/**
 * Domain model representing a periodic alarm.
 *
 * ### Gap semantics
 * [gapDays] is the number of days to skip between rings — NOT the interval.
 *
 *   gapDays = 0  →  rings every day (no days skipped)
 *   gapDays = 1  →  rings every 2nd day (skip 1 day between rings)
 *   gapDays = 2  →  rings every 3rd day (skip 2 days between rings)
 *
 * The first ring happens on [startDateEpochDay] + [gapDays] + 1 at [hour]:[minute].
 * Each subsequent ring is [gapDays] + 1 days after the previous one.
 *
 * @property id                 Unique identifier (0 = not yet persisted).
 * @property label              User-defined reminder message shown in notifications.
 * @property hour               Hour of the day (0–23) when the alarm should ring.
 * @property minute             Minute (0–59) when the alarm should ring.
 * @property gapDays            Number of days to skip between rings (0 = daily).
 * @property startDateEpochDay  The start date as a LocalDate epoch-day (days since 1970-01-01).
 *                              The first ring fires [gapDays]+1 days after this date.
 * @property isEnabled          Whether the alarm is currently active.
 * @property nextAlarmTime      Epoch milliseconds of the next scheduled fire time.
 */
data class Alarm(
    val id: Long = 0L,
    val label: String = "",
    val hour: Int = 8,
    val minute: Int = 0,
    val gapDays: Int = 0,
    val startDateEpochDay: Long = java.time.LocalDate.now().toEpochDay(),
    val isEnabled: Boolean = true,
    val nextAlarmTime: Long = 0L,
)
