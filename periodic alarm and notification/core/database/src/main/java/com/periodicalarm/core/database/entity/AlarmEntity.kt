package com.periodicalarm.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.periodicalarm.core.model.Alarm
import java.time.LocalDate

@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    @ColumnInfo(name = "label")
    val label: String,

    @ColumnInfo(name = "hour")
    val hour: Int,

    @ColumnInfo(name = "minute")
    val minute: Int,

    /** Number of days to skip between rings (0 = every day, 1 = every 2nd day, etc.) */
    @ColumnInfo(name = "gap_days")
    val gapDays: Int,

    /** Start date as epoch-day (days since 1970-01-01). First ring = startDate + gapDays + 1. */
    @ColumnInfo(name = "start_date_epoch_day")
    val startDateEpochDay: Long,

    @ColumnInfo(name = "is_enabled")
    val isEnabled: Boolean,

    @ColumnInfo(name = "next_alarm_time")
    val nextAlarmTime: Long,
)

fun AlarmEntity.toModel(): Alarm = Alarm(
    id = id,
    label = label,
    hour = hour,
    minute = minute,
    gapDays = gapDays,
    startDateEpochDay = startDateEpochDay,
    isEnabled = isEnabled,
    nextAlarmTime = nextAlarmTime,
)

fun Alarm.toEntity(): AlarmEntity = AlarmEntity(
    id = id,
    label = label,
    hour = hour,
    minute = minute,
    gapDays = gapDays,
    startDateEpochDay = startDateEpochDay,
    isEnabled = isEnabled,
    nextAlarmTime = nextAlarmTime,
)
