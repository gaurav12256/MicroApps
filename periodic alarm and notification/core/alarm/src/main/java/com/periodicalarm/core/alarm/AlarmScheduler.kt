package com.periodicalarm.core.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.periodicalarm.core.model.Alarm
import com.periodicalarm.core.model.AlarmConstants
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Schedules and cancels exact alarms using [AlarmManager].
 *
 * ### Gap-days semantics
 * The interval between rings is ([Alarm.gapDays] + 1) days.
 *
 *   gapDays = 0  →  rings every day
 *   gapDays = 1  →  rings every 2nd day (1 day is skipped between rings)
 *   gapDays = 2  →  rings every 3rd day (2 days are skipped between rings)
 *
 * The first ring fires on [Alarm.startDateEpochDay] + [Alarm.gapDays] + 1.
 * Subsequent rings are each ([Alarm.gapDays] + 1) days after the previous one.
 *
 * Two exact triggers are set per alarm:
 *  1. Pre-alarm  – [AlarmConstants.PRE_ALARM_OFFSET_MINUTES] before the fire time.
 *  2. Alarm fire – at the exact fire time.
 *
 * Both use setAlarmClock() so the system wakes the device even in Doze mode.
 */
@Singleton
class AlarmScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    /**
     * Schedule (or reschedule) both the pre-alarm and the alarm-fire trigger.
     *
     * @return The epoch-ms of the next fire time that was scheduled.
     */
    fun schedule(alarm: Alarm): Long {
        val fireTime = nextFireTimeMs(alarm)
        scheduleAt(alarm.id, fireTime)
        return fireTime
    }

    /**
     * Skip the immediate next ring (today's) and schedule the occurrence AFTER it.
     * Used when the user taps "Skip today" on the 5-minute reminder.
     *
     * @return The epoch-ms of the rescheduled (skipped-to) fire time.
     */
    fun scheduleSkippingToday(alarm: Alarm): Long {
        val zone = ZoneId.systemDefault()
        val immediateNext = nextFireDateTimeAfter(alarm, LocalDateTime.now(zone))
        val afterThat = nextFireDateTimeAfter(alarm, immediateNext)
        val fireTime = afterThat.atZone(zone).toInstant().toEpochMilli()
        scheduleAt(alarm.id, fireTime)
        return fireTime
    }

    /** Set both the pre-alarm and alarm-fire exact triggers for a given fire time. */
    private fun scheduleAt(alarmId: Long, fireTimeMs: Long) {
        val preAlarmTime = fireTimeMs - AlarmConstants.PRE_ALARM_OFFSET_MINUTES * 60_000L
        scheduleExact(alarmId, preAlarmTime, AlarmConstants.ACTION_PRE_ALARM)
        scheduleExact(alarmId, fireTimeMs, AlarmConstants.ACTION_ALARM_FIRE)
    }

    /** Cancel both the pre-alarm and the alarm-fire triggers for this alarm. */
    fun cancel(alarm: Alarm) {
        cancel(alarm.id, AlarmConstants.ACTION_PRE_ALARM)
        cancel(alarm.id, AlarmConstants.ACTION_ALARM_FIRE)
    }

    /** Cancel by ID (used when the full Alarm object is not available). */
    fun cancelById(alarmId: Long) {
        cancel(alarmId, AlarmConstants.ACTION_PRE_ALARM)
        cancel(alarmId, AlarmConstants.ACTION_ALARM_FIRE)
    }

    // -------------------------------------------------------------------------
    // Fire-time calculation
    // -------------------------------------------------------------------------

    /**
     * Compute the next fire epoch-ms.
     *
     * The first candidate is the start date itself at [Alarm.hour]:[Alarm.minute].
     * If that moment is still in the future, that IS the first ring — no gap is applied yet.
     * If it has already passed, the gap cycle begins: advance by (gapDays + 1) days from
     * startDate until we land on a future date/time.
     *
     * Examples (start = today, now = 00:18, ring time = 08:00):
     *   gapDays = 0 → first ring today at 08:00 (still future)
     *   gapDays = 1 → first ring today at 08:00 (still future)
     *   gapDays = 2 → first ring today at 08:00 (still future)
     *
     * Examples (start = today, now = 09:00, ring time = 08:00 — already passed):
     *   gapDays = 0 → first ring tomorrow (interval = 1 day)
     *   gapDays = 1 → first ring in 2 days (interval = 2 days)
     *   gapDays = 2 → first ring in 3 days (interval = 3 days)
     */
    fun nextFireTimeMs(alarm: Alarm): Long {
        val zone = ZoneId.systemDefault()
        return nextFireDateTimeAfter(alarm, LocalDateTime.now(zone))
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    }

    /**
     * Compute the first ring date/time that is strictly after [after].
     *
     * The first candidate is the start date itself at [Alarm.hour]:[Alarm.minute].
     * If that is not after [after], advance by (gapDays + 1) days until it is.
     */
    private fun nextFireDateTimeAfter(alarm: Alarm, after: LocalDateTime): LocalDateTime {
        val ringTime = LocalTime.of(alarm.hour, alarm.minute)
        val intervalDays = alarm.gapDays + 1L
        val startDate = LocalDate.ofEpochDay(alarm.startDateEpochDay)

        var candidate = startDate
        while (!LocalDateTime.of(candidate, ringTime).isAfter(after)) {
            candidate = candidate.plusDays(intervalDays)
        }
        return LocalDateTime.of(candidate, ringTime)
    }

    // -------------------------------------------------------------------------
    // AlarmManager helpers
    // -------------------------------------------------------------------------

    private fun scheduleExact(alarmId: Long, triggerAtMs: Long, action: String) {
        val pendingIntent = buildPendingIntent(alarmId, action) ?: return
        val info = AlarmManager.AlarmClockInfo(triggerAtMs, buildShowIntent())
        alarmManager.setAlarmClock(info, pendingIntent)
    }

    private fun cancel(alarmId: Long, action: String) {
        val pendingIntent = buildPendingIntent(alarmId, action, PendingIntent.FLAG_NO_CREATE)
            ?: return
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun buildPendingIntent(
        alarmId: Long,
        action: String,
        extraFlags: Int = 0,
    ): PendingIntent? {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            this.action = action
            putExtra(AlarmConstants.EXTRA_ALARM_ID, alarmId)
        }
        val requestCode = alarmId.toInt() +
                if (action == AlarmConstants.ACTION_PRE_ALARM) 0 else 1_000_000
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE or extraFlags,
        )
    }

    private fun buildShowIntent(): PendingIntent {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent()
        return PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
