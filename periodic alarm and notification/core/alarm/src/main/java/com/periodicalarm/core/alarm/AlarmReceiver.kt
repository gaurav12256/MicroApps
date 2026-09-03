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
 * Receives broadcasted alarm intents from [AlarmScheduler] and from notification actions.
 *
 * - [AlarmConstants.ACTION_PRE_ALARM_HOUR]   → "rings in 1 hour" reminder.
 * - [AlarmConstants.ACTION_PRE_ALARM_SOON]   → "rings in 5 minutes" reminder.
 * - [AlarmConstants.ACTION_ALARM_FIRE]       → starts [AlarmService], reschedules the slot.
 * - [AlarmConstants.ACTION_DISMISS_ALARM]    → stops the ringing [AlarmService].
 * - [AlarmConstants.ACTION_SKIP_OCCURRENCE]  → drops one upcoming ring, keeps the series.
 *
 * Every intent carries an alarm id and a slot index, because an alarm may ring up to three
 * times a day and each ring must be reminded, dismissed and skipped independently.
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
        val slotIndex = intent.getIntExtra(AlarmConstants.EXTRA_SLOT_INDEX, 0)

        when (intent.action) {

            // ── Alarm rings ──────────────────────────────────────────────────
            AlarmConstants.ACTION_ALARM_FIRE -> {
                // Start the foreground service SYNCHRONOUSLY — before ANY database work.
                // On Android 12+ an app may only start a foreground service from the
                // background while it holds the temporary exemption granted when an exact
                // alarm is delivered. A suspending Room read first would push this call
                // outside that window on a cold start and the alarm would never ring.
                AlarmService.start(context, alarmId, slotIndex)

                val pending = goAsync()
                scope.launch {
                    try {
                        // Both reminders have served their purpose now.
                        notificationHelper.cancelReminders(alarmId, slotIndex)

                        val alarm = repository.getAlarm(alarmId)
                        if (alarm != null && alarm.isEnabled) {
                            val nextTime = scheduler.schedule(alarm)
                            repository.updateNextAlarmTime(alarm.id, nextTime)
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }

            // ── Reminder: one hour to go ─────────────────────────────────────
            AlarmConstants.ACTION_PRE_ALARM_HOUR -> {
                val pending = goAsync()
                scope.launch {
                    try {
                        val alarm = repository.getAlarm(alarmId)
                        if (alarm != null && alarm.isEnabled) {
                            notificationHelper.showHourReminder(alarm, slotIndex)
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }

            // ── Reminder: five minutes to go ─────────────────────────────────
            AlarmConstants.ACTION_PRE_ALARM_SOON -> {
                val pending = goAsync()
                scope.launch {
                    try {
                        val alarm = repository.getAlarm(alarmId)
                        if (alarm != null && alarm.isEnabled) {
                            // Replace the hour-ahead notice rather than stacking on it.
                            notificationHelper.cancelHourReminder(alarmId, slotIndex)
                            notificationHelper.showSoonReminder(alarm, slotIndex)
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
                        notificationHelper.cancelAlarmNotification(alarmId, slotIndex)
                    } finally {
                        pending.finish()
                    }
                }
            }

            // ── Skip just this one upcoming ring ─────────────────────────────
            AlarmConstants.ACTION_SKIP_OCCURRENCE -> {
                val pending = goAsync()
                scope.launch {
                    try {
                        notificationHelper.cancelReminders(alarmId, slotIndex)
                        val alarm = repository.getAlarm(alarmId)
                        if (alarm != null) {
                            val nextEarliest = scheduler.skipNextOccurrence(alarm, slotIndex)
                            repository.updateNextAlarmTime(alarm.id, nextEarliest)
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }
}
