package com.periodicalarm.core.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.periodicalarm.core.database.repository.AlarmRepository
import com.periodicalarm.core.model.AlarmConstants
import com.periodicalarm.core.notification.NotificationHelper
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Receives broadcasted alarm intents from [AlarmScheduler] and the UI.
 *
 * - [AlarmConstants.ACTION_PRE_ALARM]     → shows the 5-minute reminder notification.
 * - [AlarmConstants.ACTION_ALARM_FIRE]    → starts [AlarmService] and reschedules next.
 * - [AlarmConstants.ACTION_DISMISS_ALARM] → stops the ringing [AlarmService].
 * - [AlarmConstants.ACTION_SKIP_TODAY]    → cancels today's ring, keeps future occurrences.
 *
 * Because the alarms are scheduled with setAlarmClock(), this receiver is granted a
 * temporary background allow-list when an alarm fires, permitting it to start the
 * foreground [AlarmService]. We start the service SYNCHRONOUSLY and use goAsync() to
 * finish the database work (rescheduling) without dropping the broadcast early.
 */
@AndroidEntryPoint
class AlarmReceiver : BroadcastReceiver() {

    @Inject lateinit var repository: AlarmRepository
    @Inject lateinit var scheduler: AlarmScheduler
    @Inject lateinit var notificationHelper: NotificationHelper

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        val alarmId = intent.getLongExtra(AlarmConstants.EXTRA_ALARM_ID, -1L)
        if (alarmId == -1L) return

        when (intent.action) {

            // ── 5-minute reminder ────────────────────────────────────────────
            AlarmConstants.ACTION_PRE_ALARM -> {
                val pending = goAsync()
                scope.launch {
                    try {
                        val alarm = repository.getAlarm(alarmId)
                        if (alarm != null) notificationHelper.showPreAlarmNotification(alarm)
                    } finally {
                        pending.finish()
                    }
                }
            }

            // ── Alarm fires ──────────────────────────────────────────────────
            AlarmConstants.ACTION_ALARM_FIRE -> {
                // Start the foreground service SYNCHRONOUSLY (inside the broadcast window).
                // The label is read from the DB first so the notification / full-screen
                // UI shows the reminder text. This DB read is a fast indexed lookup.
                val pending = goAsync()
                scope.launch {
                    try {
                        val alarm = repository.getAlarm(alarmId)
                        if (alarm != null) {
                            AlarmService.start(context, alarm.id, alarm.label)
                            // Reschedule the next occurrence
                            val nextTime = scheduler.schedule(alarm)
                            repository.updateNextAlarmTime(alarm.id, nextTime)
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }

            // ── Dismiss the ringing alarm ────────────────────────────────────
            AlarmConstants.ACTION_DISMISS_ALARM -> {
                AlarmService.stop(context)
                val pending = goAsync()
                scope.launch {
                    try {
                        notificationHelper.cancelAlarmNotification(alarmId)
                    } finally {
                        pending.finish()
                    }
                }
            }

            // ── Skip today's ring (from the reminder) ────────────────────────
            AlarmConstants.ACTION_SKIP_TODAY -> {
                val pending = goAsync()
                scope.launch {
                    try {
                        val alarm = repository.getAlarm(alarmId)
                        if (alarm != null) {
                            val nextTime = scheduler.scheduleSkippingToday(alarm)
                            repository.updateNextAlarmTime(alarm.id, nextTime)
                        }
                        notificationHelper.cancelPreAlarmNotification(alarmId)
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}
