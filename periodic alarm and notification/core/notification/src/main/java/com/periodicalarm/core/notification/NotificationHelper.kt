package com.periodicalarm.core.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.periodicalarm.core.model.Alarm
import com.periodicalarm.core.model.AlarmConstants
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Centralises all notification creation for the Periodic Alarm app.
 *
 * Two channels are used:
 *  - [AlarmConstants.CHANNEL_ID_PRE_ALARM]  – high-importance reminders shown ahead of time.
 *  - [AlarmConstants.CHANNEL_ID_ALARM]      – max-importance notification shown while ringing.
 *
 * Every method takes a slot index as well as an alarm id, because an alarm can ring up to
 * three times a day and each ring needs its own notification and its own "Skip it" action.
 */
@Singleton
class NotificationHelper @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    // -------------------------------------------------------------------------
    // Channel setup
    // -------------------------------------------------------------------------

    fun createNotificationChannels() {
        val preAlarmChannel = NotificationChannel(
            AlarmConstants.CHANNEL_ID_PRE_ALARM,
            "Upcoming Alarms",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Reminders shown 1 hour and 5 minutes before an alarm rings"
            enableVibration(true)
        }

        val alarmChannel = NotificationChannel(
            AlarmConstants.CHANNEL_ID_ALARM,
            "Ringing Alarm",
            NotificationManager.IMPORTANCE_MAX,
        ).apply {
            description = "Full-screen notification shown while the alarm is ringing"
            enableVibration(true)
            setBypassDnd(true)
        }

        notificationManager.createNotificationChannels(listOf(preAlarmChannel, alarmChannel))
    }

    // -------------------------------------------------------------------------
    // Reminders
    // -------------------------------------------------------------------------

    /** "Alarm in 1 hour" — the early heads-up, with a Skip it action. */
    fun showHourReminder(alarm: Alarm, slotIndex: Int) {
        val time = alarm.ringTimes.getOrNull(slotIndex) ?: return
        notificationManager.notify(
            AlarmConstants.notificationId(
                AlarmConstants.NOTIFICATION_ID_PRE_HOUR_BASE, alarm.id, slotIndex,
            ),
            buildReminder(
                alarm = alarm,
                slotIndex = slotIndex,
                title = "Alarm in 1 hour",
                timeText = time.toDisplay(),
            ),
        )
    }

    /** "Alarm in 5 minutes" — the final nudge, with a Skip it action. */
    fun showSoonReminder(alarm: Alarm, slotIndex: Int) {
        val time = alarm.ringTimes.getOrNull(slotIndex) ?: return
        notificationManager.notify(
            AlarmConstants.notificationId(
                AlarmConstants.NOTIFICATION_ID_PRE_SOON_BASE, alarm.id, slotIndex,
            ),
            buildReminder(
                alarm = alarm,
                slotIndex = slotIndex,
                title = "Alarm in 5 minutes",
                timeText = time.toDisplay(),
            ),
        )
    }

    private fun buildReminder(
        alarm: Alarm,
        slotIndex: Int,
        title: String,
        timeText: String,
    ): Notification {
        val message = buildString {
            append(timeText)
            if (alarm.timesPerDay > 1) {
                append("  ·  ring ${slotIndex + 1} of ${alarm.timesPerDay}")
            }
            if (alarm.label.isNotBlank()) {
                append("\n")
                append(alarm.label)
            }
        }

        return NotificationCompat.Builder(context, AlarmConstants.CHANNEL_ID_PRE_ALARM)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(alarm.label.ifBlank { timeText })
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(buildLaunchPendingIntent())
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Skip it",
                buildSkipPendingIntent(alarm.id, slotIndex),
            )
            .build()
    }

    // -------------------------------------------------------------------------
    // Alarm-firing notification (foreground service)
    // -------------------------------------------------------------------------

    /**
     * Build the foreground-service notification shown while the alarm rings.
     *
     * Built purely from ids and a label (no database read) so [AlarmService] can call
     * startForeground() immediately.
     */
    fun buildAlarmNotification(
        alarmId: Long,
        slotIndex: Int,
        label: String,
        dismissIntent: PendingIntent,
        fullScreenIntent: PendingIntent,
    ): Notification {
        val message = label.ifBlank { "Your alarm is ringing" }
        return NotificationCompat.Builder(context, AlarmConstants.CHANNEL_ID_ALARM)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("⏰ Alarm Ringing")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(fullScreenIntent)
            .setFullScreenIntent(fullScreenIntent, /* highPriority */ true)
            .addAction(android.R.drawable.ic_media_pause, "Dismiss", dismissIntent)
            .build()
    }

    /** Post the ringing notification directly (fallback if startForeground is refused). */
    fun notifyAlarm(alarmId: Long, slotIndex: Int, notification: Notification) {
        notificationManager.notify(
            AlarmConstants.notificationId(
                AlarmConstants.NOTIFICATION_ID_ALARM_BASE, alarmId, slotIndex,
            ),
            notification,
        )
    }

    // -------------------------------------------------------------------------
    // Cancel helpers
    // -------------------------------------------------------------------------

    fun cancelHourReminder(alarmId: Long, slotIndex: Int) {
        notificationManager.cancel(
            AlarmConstants.notificationId(
                AlarmConstants.NOTIFICATION_ID_PRE_HOUR_BASE, alarmId, slotIndex,
            )
        )
    }

    fun cancelSoonReminder(alarmId: Long, slotIndex: Int) {
        notificationManager.cancel(
            AlarmConstants.notificationId(
                AlarmConstants.NOTIFICATION_ID_PRE_SOON_BASE, alarmId, slotIndex,
            )
        )
    }

    /** Clear both reminders for a slot. */
    fun cancelReminders(alarmId: Long, slotIndex: Int) {
        cancelHourReminder(alarmId, slotIndex)
        cancelSoonReminder(alarmId, slotIndex)
    }

    fun cancelAlarmNotification(alarmId: Long, slotIndex: Int) {
        notificationManager.cancel(
            AlarmConstants.notificationId(
                AlarmConstants.NOTIFICATION_ID_ALARM_BASE, alarmId, slotIndex,
            )
        )
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    /** Opens the app when the user taps the notification body. */
    private fun buildLaunchPendingIntent(): PendingIntent {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent()
        return PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Broadcast → AlarmReceiver → skip this one ring, keep future occurrences. */
    private fun buildSkipPendingIntent(alarmId: Long, slotIndex: Int): PendingIntent {
        val intent = Intent(AlarmConstants.ACTION_SKIP_OCCURRENCE).apply {
            setPackage(context.packageName)
            putExtra(AlarmConstants.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmConstants.EXTRA_SLOT_INDEX, slotIndex)
        }
        return PendingIntent.getBroadcast(
            context,
            AlarmConstants.requestCode(alarmId, slotIndex, AlarmConstants.RC_KIND_SKIP),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
