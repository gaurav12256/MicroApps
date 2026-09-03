package com.periodicalarm.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.periodicalarm.core.model.Alarm
import com.periodicalarm.core.model.AlarmTime

@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "label")
    val label: String,

    /**
     * The alarm's ring times, stored as a comma-separated list of minutes-since-midnight
     * (e.g. "480,840,1200" for 08:00, 14:00 and 20:00).
     *
     * A delimited string keeps this a single-table schema; the list is short and bounded
     * by [com.periodicalarm.core.model.AlarmConstants.MAX_TIMES_PER_DAY].
     */
    @ColumnInfo(name = "times_of_day")
    val timesOfDay: String,

    /** Number of days to skip between ring days (0 = every day, 1 = every 2nd day, etc.) */
    @ColumnInfo(name = "gap_days")
    val gapDays: Int,

    /** Start date as epoch-day (days since 1970-01-01). */
    @ColumnInfo(name = "start_date_epoch_day")
    val startDateEpochDay: Long,

    @ColumnInfo(name = "is_enabled")
    val isEnabled: Boolean,

    @ColumnInfo(name = "next_alarm_time")
    val nextAlarmTime: Long,
)

// ─────────────────────────────────────────────────────────────────────────────
// Mapping
// ─────────────────────────────────────────────────────────────────────────────

/** Encode ring times as "480,840". Always emits at least one entry. */
internal fun List<AlarmTime>.encode(): String =
    joinToString(",") { it.minutesOfDay.toString() }
        .ifBlank { AlarmTime(8, 0).minutesOfDay.toString() }

/** Decode "480,840"; tolerates blank or malformed data by falling back to 08:00. */
internal fun String.decodeAlarmTimes(): List<AlarmTime> {
    val parsed = split(',')
        .mapNotNull { it.trim().toIntOrNull() }
        .map { AlarmTime.ofMinutesOfDay(it) }
    return parsed.ifEmpty { listOf(AlarmTime(8, 0)) }
}

fun AlarmEntity.toModel(): Alarm = Alarm(
    id = id,
    label = label,
    times = timesOfDay.decodeAlarmTimes(),
    gapDays = gapDays,
    startDateEpochDay = startDateEpochDay,
    isEnabled = isEnabled,
    nextAlarmTime = nextAlarmTime,
)

fun Alarm.toEntity(): AlarmEntity = AlarmEntity(
    id = id,
    label = label,
    // Persist the normalised list so slot indexes match what the scheduler used.
    timesOfDay = ringTimes.encode(),
    gapDays = gapDays,
    startDateEpochDay = startDateEpochDay,
    isEnabled = isEnabled,
    nextAlarmTime = nextAlarmTime,
)
