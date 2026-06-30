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
 *  - [AlarmConstants.CHANNEL_ID_PRE_ALARM]  – high-importance reminder shown 5 min before.
 *  - [AlarmConstants.CHANNEL_ID_ALARM]      – max-importance notification shown while ringing.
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
            description = "Reminder shown 5 minutes before the alarm rings"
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
    // Pre-alarm reminder (5 minutes before) — with a "Skip today" button
    // -------------------------------------------------------------------------

    fun showPreAlarmNotification(alarm: Alarm) {
        val message = alarm.label.ifBlank { "Alarm is about to ring" }

        val notification = NotificationCompat.Builder(context, AlarmConstants.CHANNEL_ID_PRE_ALARM)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Upcoming Alarm in 5 minutes")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(buildLaunchPendingIntent())
            // "Skip today" — cancels the imminent ring but keeps future occurrences.
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Skip today",
                buildSkipTodayPendingIntent(alarm.id),
            )
            .build()

        notificationManager.notify(
            (AlarmConstants.NOTIFICATION_ID_PRE_ALARM_BASE + alarm.id).toInt(),
            notification,
        )
    }

    // -------------------------------------------------------------------------
    // Alarm-firing notification (foreground service) — built from id + label only
    // -------------------------------------------------------------------------

    /**
     * Build the foreground-service notification shown while the alarm rings.
     *
     * Built purely from [alarmId] + [label] (no DB read) so the service can call
     * startForeground() immediately. Includes a "Dismiss" action and a
     * fullScreenIntent that launches [AlarmRingingActivity] over the lock screen.
     */
    fun buildAlarmNotification(
        alarmId: Long,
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
            .addAction(
                android.R.drawable.ic_media_pause,
                "Dismiss",
                dismissIntent,
            )
            .build()
    }

    // -------------------------------------------------------------------------
    // Cancel helpers
    // -------------------------------------------------------------------------

    fun cancelPreAlarmNotification(alarmId: Long) {
        notificationManager.cancel((AlarmConstants.NOTIFICATION_ID_PRE_ALARM_BASE + alarmId).toInt())
    }

    fun cancelAlarmNotification(alarmId: Long) {
        notificationManager.cancel((AlarmConstants.NOTIFICATION_ID_ALARM_BASE + alarmId).toInt())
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

    /** Broadcast → AlarmReceiver → skip today's ring, keep future occurrences. */
    private fun buildSkipTodayPendingIntent(alarmId: Long): PendingIntent {
        val intent = Intent(AlarmConstants.ACTION_SKIP_TODAY).apply {
            setPackage(context.packageName)
            putExtra(AlarmConstants.EXTRA_ALARM_ID, alarmId)
        }
        return PendingIntent.getBroadcast(
            context,
            (alarmId + 4_000_000L).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
