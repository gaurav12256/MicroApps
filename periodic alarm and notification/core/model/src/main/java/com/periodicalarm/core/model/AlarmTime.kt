package com.periodicalarm.core.model

/**
 * A single time-of-day at which an alarm rings.
 *
 * An [Alarm] holds one to [AlarmConstants.MAX_TIMES_PER_DAY] of these, so a user can be
 * reminded two or three times on each of the alarm's ring days.
 */
data class AlarmTime(
    val hour: Int,
    val minute: Int,
) : Comparable<AlarmTime> {

    /** Minutes since midnight — the storage and sort key. */
    val minutesOfDay: Int get() = hour * 60 + minute

    override fun compareTo(other: AlarmTime): Int =
        minutesOfDay.compareTo(other.minutesOfDay)

    /** "08:05" — stable, locale-independent, used for logging and storage. */
    fun toIso(): String =
        "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"

    /** "8:05 AM" — for display. */
    fun toDisplay(): String {
        val h = if (hour % 12 == 0) 12 else hour % 12
        val m = minute.toString().padStart(2, '0')
        val amPm = if (hour < 12) "AM" else "PM"
        return "$h:$m $amPm"
    }

    companion object {
        fun ofMinutesOfDay(minutesOfDay: Int): AlarmTime {
            val safe = ((minutesOfDay % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY
            return AlarmTime(hour = safe / 60, minute = safe % 60)
        }

        /** Sensible defaults when the user increases the number of rings per day. */
        val DEFAULTS = listOf(
            AlarmTime(8, 0),
            AlarmTime(14, 0),
            AlarmTime(20, 0),
        )

        const val MINUTES_PER_DAY = 24 * 60
    }
}
