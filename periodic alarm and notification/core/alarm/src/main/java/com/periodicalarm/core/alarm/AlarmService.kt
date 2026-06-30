package com.periodicalarm.core.alarm

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.periodicalarm.core.model.AlarmConstants
import com.periodicalarm.core.notification.NotificationHelper
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Foreground service that plays the alarm ringtone and vibration.
 *
 * To satisfy Android's "call startForeground() within 5 seconds" requirement, the
 * notification is built entirely from the intent extras (alarm id + label) with NO
 * database read — startForeground() is the very first thing we do.
 *
 * Persists until the user dismisses via:
 *  - The "Dismiss" button in the notification,
 *  - The swipe-up gesture on [AlarmRingingActivity], or
 *  - [stop] called explicitly.
 */
@AndroidEntryPoint
class AlarmService : Service() {

    @Inject lateinit var notificationHelper: NotificationHelper

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val alarmId = intent?.getLongExtra(AlarmConstants.EXTRA_ALARM_ID, -1L) ?: -1L
        if (alarmId == -1L) {
            stopSelf()
            return START_NOT_STICKY
        }
        val label = intent?.getStringExtra(AlarmConstants.EXTRA_ALARM_LABEL) ?: ""

        // Call startForeground() IMMEDIATELY — built only from intent extras, no DB read.
        val notification = notificationHelper.buildAlarmNotification(
            alarmId = alarmId,
            label = label,
            dismissIntent = buildDismissPendingIntent(alarmId),
            fullScreenIntent = buildFullScreenPendingIntent(alarmId, label),
        )
        startForeground(notificationIdForAlarm(alarmId), notification)

        startRinging()
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        stopRinging()
    }

    // -------------------------------------------------------------------------
    // Ringing helpers
    // -------------------------------------------------------------------------

    private fun startRinging() {
        if (mediaPlayer != null) return // already ringing

        val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

        mediaPlayer = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            setDataSource(this@AlarmService, ringtoneUri)
            isLooping = true
            prepare()
            start()
        }
        startVibration()
    }

    private fun startVibration() {
        val pattern = longArrayOf(0, 600, 400, 600, 400)
        vibrator = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
        }
        vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
    }

    private fun stopRinging() {
        mediaPlayer?.apply {
            runCatching { if (isPlaying) stop() }
            release()
        }
        mediaPlayer = null
        vibrator?.cancel()
        vibrator = null
    }

    // -------------------------------------------------------------------------
    // PendingIntents
    // -------------------------------------------------------------------------

    /** Broadcast → AlarmReceiver → stop this service. */
    private fun buildDismissPendingIntent(alarmId: Long): PendingIntent {
        val intent = Intent(this, AlarmReceiver::class.java).apply {
            action = AlarmConstants.ACTION_DISMISS_ALARM
            putExtra(AlarmConstants.EXTRA_ALARM_ID, alarmId)
        }
        return PendingIntent.getBroadcast(
            this,
            (alarmId + 2_000_000L).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Activity → full-screen alarm UI shown over the lock screen. */
    private fun buildFullScreenPendingIntent(alarmId: Long, label: String): PendingIntent {
        val intent = AlarmRingingActivity.createIntent(this, alarmId, label)
        return PendingIntent.getActivity(
            this,
            (alarmId + 3_000_000L).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun notificationIdForAlarm(alarmId: Long) =
        (AlarmConstants.NOTIFICATION_ID_ALARM_BASE + alarmId).toInt()

    // -------------------------------------------------------------------------
    // Companion
    // -------------------------------------------------------------------------

    companion object {
        fun start(context: Context, alarmId: Long, label: String) {
            val intent = Intent(context, AlarmService::class.java).apply {
                putExtra(AlarmConstants.EXTRA_ALARM_ID, alarmId)
                putExtra(AlarmConstants.EXTRA_ALARM_LABEL, label)
            }
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AlarmService::class.java))
        }
    }
}
