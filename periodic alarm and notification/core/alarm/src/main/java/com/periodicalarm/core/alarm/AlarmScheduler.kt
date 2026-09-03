package com.periodicalarm.core.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.periodicalarm.core.model.Alarm
import com.periodicalarm.core.model.AlarmConstants
import com.periodicalarm.core.model.AlarmTime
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
 * The interval between ring DAYS is ([Alarm.gapDays] + 1).
 *
 *   gapDays = 0  →  rings every day
 *   gapDays = 1  →  rings every 2nd day
 *   gapDays = 2  →  rings every 3rd day
 *
 * Ring days sit on a fixed grid starting at [Alarm.startDateEpochDay], so every ring time
 * shares the same dates and the series never drifts.
 *
 * ### Times per day
 * [Alarm.ringTimes] may hold up to [AlarmConstants.MAX_TIMES_PER_DAY] times. Each one is a
 * "slot", identified by its index in that list, and each slot gets three exact triggers:
 *
 *  1. Hour reminder – [AlarmConstants.PRE_ALARM_HOUR_OFFSET_MINUTES] before the ring.
 *  2. Soon reminder – [AlarmConstants.PRE_ALARM_SOON_OFFSET_MINUTES] before the ring.
 *  3. The ring itself.
 *
 * The ring uses setAlarmClock() so the system wakes the device even in Doze. The two
 * reminders are only notifications, so they use setExactAndAllowWhileIdle() and do not
 * clutter the status bar with a pending-alarm icon.
 */
@Singleton
class AlarmScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    /**
     * Schedule (or reschedule) every slot of [alarm].
     *
     * A disabled alarm is cancelled instead.
     *
     * @return epoch-ms of the EARLIEST upcoming ring across all slots.
     */
    fun schedule(alarm: Alarm): Long {
        // Always clear the previous arrangement first: the number of slots may have
        // shrunk, and stale triggers would otherwise keep firing.
        cancelById(alarm.id)

        val slots = alarm.ringTimes
        val fireTimes = slots.mapIndexed { index, time ->
            val fireAt = nextFireTimeMs(alarm, time)
            if (alarm.isEnabled) scheduleSlot(alarm.id, index, fireAt)
            fireAt
        }
        return fireTimes.minOrNull() ?: 0L
    }

    /**
     * Skip only the imminent occurrence of one slot, keeping the rest of the series.
     *
     * Used by the "Skip it" action on both reminder notifications. Other slots are left
     * exactly as they are, so skipping the morning dose does not affect the evening one.
     *
     * @return epoch-ms of the earliest upcoming ring across ALL slots once the skip has
     *         been applied — suitable for storing as [Alarm.nextAlarmTime].
     */
    fun skipNextOccurrence(alarm: Alarm, slotIndex: Int): Long {
        val slots = alarm.ringTimes
        val time = slots.getOrNull(slotIndex) ?: return nextFireTimeMs(alarm)

        val zone = ZoneId.systemDefault()
        val immediateNext = nextFireDateTimeAfter(alarm, time, LocalDateTime.now(zone))
        val afterThat = nextFireDateTimeAfter(alarm, time, immediateNext)
        val skippedTo = afterThat.atZone(zone).toInstant().toEpochMilli()

        cancelSlot(alarm.id, slotIndex)
        if (alarm.isEnabled) scheduleSlot(alarm.id, slotIndex, skippedTo)

        // The skipped slot now fires later than its natural next occurrence, so the
        // earliest upcoming ring has to account for that explicitly.
        val others = slots.indices
            .filter { it != slotIndex }
            .map { nextFireTimeMs(alarm, slots[it]) }
        return (others + skippedTo).min()
    }

    /** Cancel every trigger belonging to this alarm. */
    fun cancel(alarm: Alarm) = cancelById(alarm.id)

    /**
     * Cancel by id, covering all possible slots.
     *
     * Iterates the full slot range rather than the alarm's current slot count so that
     * triggers left behind by a previously larger configuration are also removed.
     */
    fun cancelById(alarmId: Long) {
        for (slot in 0 until AlarmConstants.MAX_TIMES_PER_DAY) {
            cancelSlot(alarmId, slot)
        }
    }

    /** Whether the system currently allows this app to set exact alarms. */
    fun canScheduleExactAlarms(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    /**
     * Earliest upcoming ring across all slots — used to display "next alarm" without
     * touching AlarmManager.
     */
    fun nextFireTimeMs(alarm: Alarm): Long =
        alarm.ringTimes.minOfOrNull { nextFireTimeMs(alarm, it) } ?: 0L

    // -------------------------------------------------------------------------
    // Per-slot scheduling
    // -------------------------------------------------------------------------

    private fun scheduleSlot(alarmId: Long, slotIndex: Int, fireAtMs: Long) {
        val now = System.currentTimeMillis()

        val hourReminderAt = fireAtMs - AlarmConstants.PRE_ALARM_HOUR_OFFSET_MINUTES * 60_000L
        val soonReminderAt = fireAtMs - AlarmConstants.PRE_ALARM_SOON_OFFSET_MINUTES * 60_000L

        // Only arm reminders that are still in the future — handing AlarmManager a past
        // trigger makes it fire immediately, which would show a bogus "in 1 hour" notice
        // for an alarm created less than an hour ahead.
        if (hourReminderAt > now) {
            scheduleInexactWakeup(
                alarmId, slotIndex, hourReminderAt,
                AlarmConstants.ACTION_PRE_ALARM_HOUR, AlarmConstants.RC_KIND_PRE_HOUR,
            )
        }
        if (soonReminderAt > now) {
            scheduleInexactWakeup(
                alarmId, slotIndex, soonReminderAt,
                AlarmConstants.ACTION_PRE_ALARM_SOON, AlarmConstants.RC_KIND_PRE_SOON,
            )
        }
        scheduleAlarmClock(alarmId, slotIndex, fireAtMs)
    }

    private fun cancelSlot(alarmId: Long, slotIndex: Int) {
        cancelTrigger(alarmId, slotIndex, AlarmConstants.ACTION_ALARM_FIRE, AlarmConstants.RC_KIND_FIRE)
        cancelTrigger(alarmId, slotIndex, AlarmConstants.ACTION_PRE_ALARM_HOUR, AlarmConstants.RC_KIND_PRE_HOUR)
        cancelTrigger(alarmId, slotIndex, AlarmConstants.ACTION_PRE_ALARM_SOON, AlarmConstants.RC_KIND_PRE_SOON)
    }

    // -------------------------------------------------------------------------
    // Fire-time calculation
    // -------------------------------------------------------------------------

    /** Next epoch-ms at which [time] rings, strictly in the future. */
    fun nextFireTimeMs(alarm: Alarm, time: AlarmTime): Long {
        val zone = ZoneId.systemDefault()
        return nextFireDateTimeAfter(alarm, time, LocalDateTime.now(zone))
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
    }

    /**
     * First ring date/time for [time] that is strictly after [after].
     *
     * Candidates start at the alarm's start date and advance in whole (gapDays + 1) steps,
     * so results always stay on the alarm's ring-day grid.
     */
    private fun nextFireDateTimeAfter(
        alarm: Alarm,
        time: AlarmTime,
        after: LocalDateTime,
    ): LocalDateTime {
        val ringTime = LocalTime.of(time.hour, time.minute)
        val intervalDays = alarm.gapDays + 1L
        var candidate = LocalDate.ofEpochDay(alarm.startDateEpochDay)

        // Fast-forward whole cycles first, so a start date years in the past does not
        // cost thousands of single-day iterations.
        val afterDate = after.toLocalDate()
        if (candidate.isBefore(afterDate)) {
            val days = java.time.temporal.ChronoUnit.DAYS.between(candidate, afterDate)
            candidate = candidate.plusDays((days / intervalDays) * intervalDays)
        }
        while (!LocalDateTime.of(candidate, ringTime).isAfter(after)) {
            candidate = candidate.plusDays(intervalDays)
        }
        return LocalDateTime.of(candidate, ringTime)
    }

    // -------------------------------------------------------------------------
    // AlarmManager helpers
    // -------------------------------------------------------------------------

    /** The ring itself: a real alarm clock so it survives Doze and shows in the status bar. */
    private fun scheduleAlarmClock(alarmId: Long, slotIndex: Int, triggerAtMs: Long) {
        val pendingIntent = buildPendingIntent(
            alarmId, slotIndex, AlarmConstants.ACTION_ALARM_FIRE, AlarmConstants.RC_KIND_FIRE,
        ) ?: return
        try {
            if (canScheduleExactAlarms()) {
                val info = AlarmManager.AlarmClockInfo(triggerAtMs, buildShowIntent())
                alarmManager.setAlarmClock(info, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm denied; falling back to an inexact alarm", e)
            runCatching {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
            }
        }
    }

    /** Reminders: wake the device, but do not register as a user-visible alarm clock. */
    private fun scheduleInexactWakeup(
        alarmId: Long,
        slotIndex: Int,
        triggerAtMs: Long,
        action: String,
        kind: Int,
    ) {
        val pendingIntent = buildPendingIntent(alarmId, slotIndex, action, kind) ?: return
        try {
            if (canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact reminder denied for $action; using an inexact alarm", e)
            runCatching {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pendingIntent)
            }
        }
    }

    private fun cancelTrigger(alarmId: Long, slotIndex: Int, action: String, kind: Int) {
        val pendingIntent = buildPendingIntent(
            alarmId, slotIndex, action, kind, PendingIntent.FLAG_NO_CREATE,
        ) ?: return
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun buildPendingIntent(
        alarmId: Long,
        slotIndex: Int,
        action: String,
        kind: Int,
        extraFlags: Int = 0,
    ): PendingIntent? {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            this.action = action
            putExtra(AlarmConstants.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmConstants.EXTRA_SLOT_INDEX, slotIndex)
        }
        return PendingIntent.getBroadcast(
            context,
            AlarmConstants.requestCode(alarmId, slotIndex, kind),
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

    private companion object {
        const val TAG = "AlarmScheduler"
    }
}
