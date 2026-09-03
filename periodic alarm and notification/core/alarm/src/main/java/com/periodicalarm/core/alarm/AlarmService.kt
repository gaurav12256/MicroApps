package com.periodicalarm.core.alarm

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import com.periodicalarm.core.database.repository.AlarmRepository
import com.periodicalarm.core.model.AlarmConstants
import com.periodicalarm.core.notification.NotificationHelper
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Foreground service that plays the alarm ringtone and vibration.
 *
 * ### Why this service is built the way it is
 *
 * 1. **startForeground() is the first thing we do.** The notification is built from the
 *    intent extras alone (no database read), so we never risk the "did not call
 *    startForeground() within 5s" ANR nor the Android 12+ background-start window closing.
 *    If a label was not supplied by the caller it is loaded afterwards and the notification
 *    is quietly updated.
 *
 * 2. **A wake lock is held while ringing.** `setAlarmClock()` only holds a wake lock for the
 *    duration of the broadcast; without our own lock the CPU can suspend again and the
 *    ringtone stops (or never audibly starts) on a dozing device.
 *
 * 3. **Playback is defensive.** `RingtoneManager.getDefaultUri()` can return null, or a URI
 *    pointing at a ringtone the user has deleted. Any throw from MediaPlayer used to kill the
 *    service, which is why the alarm silently "didn't ring". We now walk a fallback chain
 *    (alarm → ringtone → notification → built-in tone generator) and never let an exception
 *    escape.
 *
 * 4. **The alarm stream volume is forced audible.** A muted alarm stream is a very common
 *    reason an alarm appears not to fire. The previous level is restored on stop.
 *
 * Persists until the user dismisses via the notification action, the swipe-up gesture on
 * [AlarmRingingActivity], or an explicit [stop].
 */
@AndroidEntryPoint
class AlarmService : Service() {

    @Inject lateinit var notificationHelper: NotificationHelper
    @Inject lateinit var repository: AlarmRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var toneGenerator: ToneGenerator? = null
    private var toneRunnable: Runnable? = null

    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var previousAlarmVolume: Int? = null

    private var currentAlarmId: Long = -1L
    private var currentSlotIndex: Int = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val alarmId = intent?.getLongExtra(AlarmConstants.EXTRA_ALARM_ID, -1L) ?: -1L
        if (alarmId == -1L) {
            // Either a bogus start or a START_STICKY restart with a null intent.
            stopSelf()
            return START_NOT_STICKY
        }

        currentAlarmId = alarmId
        currentSlotIndex = intent?.getIntExtra(AlarmConstants.EXTRA_SLOT_INDEX, 0) ?: 0
        val label = intent?.getStringExtra(AlarmConstants.EXTRA_ALARM_LABEL)

        // ── 1. Go foreground immediately, using only the intent extras ────────
        promoteToForeground(alarmId, currentSlotIndex, label ?: "")

        // ── 2. Hold the CPU awake for as long as we ring ──────────────────────
        acquireWakeLock()

        // ── 3. Start making noise (never allowed to throw) ────────────────────
        startRinging()

        // ── 4. If the caller could not supply a label, fetch it and refresh ───
        if (label == null) {
            val slot = currentSlotIndex
            scope.launch {
                val resolved = runCatching { repository.getAlarm(alarmId)?.label }.getOrNull()
                if (!resolved.isNullOrBlank()) {
                    mainHandler.post { promoteToForeground(alarmId, slot, resolved) }
                }
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        stopRinging()
        releaseWakeLock()
        scope.cancel()
    }

    // -------------------------------------------------------------------------
    // Foreground promotion
    // -------------------------------------------------------------------------

    private fun promoteToForeground(alarmId: Long, slotIndex: Int, label: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val fsiGranted = getSystemService(NotificationManager::class.java)
                ?.canUseFullScreenIntent() == true
            Log.w(TAG, "Full-screen intent granted = $fsiGranted")
        }
        val notification = notificationHelper.buildAlarmNotification(
            alarmId = alarmId,
            slotIndex = slotIndex,
            label = label,
            dismissIntent = buildDismissPendingIntent(alarmId, slotIndex),
            fullScreenIntent = buildFullScreenPendingIntent(alarmId, slotIndex, label),
        )
        try {
            startForeground(notificationIdForAlarm(alarmId, slotIndex), notification)
        } catch (t: Throwable) {
            // e.g. ForegroundServiceStartNotAllowedException on API 31+ if the
            // background-start exemption expired. Keep ringing regardless: the
            // full-screen intent notification is still posted below.
            Log.e(TAG, "startForeground failed, falling back to a plain notification", t)
            runCatching { notificationHelper.notifyAlarm(alarmId, slotIndex, notification) }
        }
    }

    // -------------------------------------------------------------------------
    // Wake lock
    // -------------------------------------------------------------------------

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(PowerManager::class.java) ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
            setReferenceCounted(false)
            runCatching { acquire(WAKE_LOCK_TIMEOUT_MS) }
        }
    }

    private fun releaseWakeLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
    }

    // -------------------------------------------------------------------------
    // Ringing
    // -------------------------------------------------------------------------

    private fun startRinging() {
        startVibration()

        if (mediaPlayer != null) return // already ringing

        audioManager = getSystemService(AudioManager::class.java)
        ensureAlarmStreamAudible()
        requestAudioFocus()

        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        for (uri in candidateRingtoneUris()) {
            if (tryPlay(uri, attributes)) return
        }

        // Nothing playable on this device — fall back to a synthesised beep so the
        // user still gets an audible alarm.
        Log.w(TAG, "No playable ringtone found; falling back to ToneGenerator")
        startToneFallback()
    }

    /**
     * Ordered list of ringtone URIs to attempt. The user's configured alarm sound comes
     * first; the remaining entries cover devices where it is unset, silent or deleted.
     */
    private fun candidateRingtoneUris(): List<Uri> = listOfNotNull(
        runCatching { RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM) }.getOrNull(),
        Settings.System.DEFAULT_ALARM_ALERT_URI,
        runCatching { RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE) }.getOrNull(),
        Settings.System.DEFAULT_RINGTONE_URI,
        Settings.System.DEFAULT_NOTIFICATION_URI,
    ).distinct()

    private fun tryPlay(uri: Uri, attributes: AudioAttributes): Boolean = try {
        val player = MediaPlayer()
        player.setAudioAttributes(attributes)
        player.setDataSource(this, uri)
        player.isLooping = true
        player.setOnErrorListener { _, what, extra ->
            Log.e(TAG, "MediaPlayer error what=$what extra=$extra for $uri")
            false
        }
        player.prepare()
        player.start()
        mediaPlayer = player
        true
    } catch (t: Throwable) {
        Log.w(TAG, "Unable to play ringtone $uri", t)
        false
    }

    /**
     * A muted alarm stream makes the alarm inaudible. Raise it to a sensible level and
     * remember the previous value so it can be restored when the alarm is dismissed.
     */
    private fun ensureAlarmStreamAudible() {
        val am = audioManager ?: return
        runCatching {
            val current = am.getStreamVolume(AudioManager.STREAM_ALARM)
            if (current > 0) return
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            previousAlarmVolume = current
            am.setStreamVolume(
                AudioManager.STREAM_ALARM,
                (max * DEFAULT_VOLUME_FRACTION).toInt().coerceAtLeast(1),
                0,
            )
        }.onFailure {
            // Changing volume can be blocked by Do Not Disturb policy. Not fatal.
            Log.w(TAG, "Could not raise alarm stream volume", it)
        }
    }

    private fun restoreAlarmStreamVolume() {
        val am = audioManager ?: return
        val previous = previousAlarmVolume ?: return
        runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, previous, 0) }
        previousAlarmVolume = null
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
        audioFocusRequest = request
        runCatching { am.requestAudioFocus(request) }
    }

    private fun abandonAudioFocus() {
        val am = audioManager
        val request = audioFocusRequest
        if (am != null && request != null) {
            runCatching { am.abandonAudioFocusRequest(request) }
        }
        audioFocusRequest = null
    }

    private fun startVibration() {
        if (vibrator != null) return
        val pattern = longArrayOf(0, 600, 400, 600, 400)
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
        }
        runCatching { vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0)) }
    }

    /** Last-resort audible alarm when no ringtone on the device can be played. */
    private fun startToneFallback() {
        runCatching {
            val generator = ToneGenerator(AudioManager.STREAM_ALARM, TONE_VOLUME)
            toneGenerator = generator
            val runnable = object : Runnable {
                override fun run() {
                    runCatching {
                        generator.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, TONE_DURATION_MS)
                    }
                    mainHandler.postDelayed(this, TONE_INTERVAL_MS)
                }
            }
            toneRunnable = runnable
            mainHandler.post(runnable)
        }.onFailure { Log.e(TAG, "ToneGenerator fallback failed", it) }
    }

    private fun stopRinging() {
        mediaPlayer?.apply {
            runCatching { if (isPlaying) stop() }
            runCatching { release() }
        }
        mediaPlayer = null

        toneRunnable?.let { mainHandler.removeCallbacks(it) }
        toneRunnable = null
        runCatching { toneGenerator?.release() }
        toneGenerator = null

        runCatching { vibrator?.cancel() }
        vibrator = null

        abandonAudioFocus()
        restoreAlarmStreamVolume()
        audioManager = null
    }

    // -------------------------------------------------------------------------
    // PendingIntents
    // -------------------------------------------------------------------------

    /** Broadcast → AlarmReceiver → stop this service. */
    private fun buildDismissPendingIntent(alarmId: Long, slotIndex: Int): PendingIntent {
        val intent = Intent(this, AlarmReceiver::class.java).apply {
            action = AlarmConstants.ACTION_DISMISS_ALARM
            putExtra(AlarmConstants.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmConstants.EXTRA_SLOT_INDEX, slotIndex)
        }
        return PendingIntent.getBroadcast(
            this,
            AlarmConstants.requestCode(alarmId, slotIndex, AlarmConstants.RC_KIND_DISMISS),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Activity → full-screen alarm UI shown over the lock screen. */
    private fun buildFullScreenPendingIntent(
        alarmId: Long,
        slotIndex: Int,
        label: String,
    ): PendingIntent {
        val intent = AlarmRingingActivity.createIntent(this, alarmId, slotIndex, label)
        return PendingIntent.getActivity(
            this,
            AlarmConstants.requestCode(alarmId, slotIndex, AlarmConstants.RC_KIND_FULL_SCREEN),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun notificationIdForAlarm(alarmId: Long, slotIndex: Int) =
        AlarmConstants.notificationId(
            AlarmConstants.NOTIFICATION_ID_ALARM_BASE, alarmId, slotIndex,
        )

    // -------------------------------------------------------------------------
    // Companion
    // -------------------------------------------------------------------------

    companion object {
        private const val TAG = "AlarmService"
        private const val WAKE_LOCK_TAG = "PeriodicAlarm:ringing"

        /** Safety valve so a never-dismissed alarm cannot hold the CPU forever. */
        private const val WAKE_LOCK_TIMEOUT_MS = 10 * 60 * 1000L

        private const val DEFAULT_VOLUME_FRACTION = 0.7f
        private const val TONE_VOLUME = 100
        private const val TONE_DURATION_MS = 1_000
        private const val TONE_INTERVAL_MS = 1_500L

        /**
         * Start the ringing service.
         *
         * MUST be called synchronously from [AlarmReceiver.onReceive] so that the
         * temporary background foreground-service exemption granted to exact alarms is
         * still in effect. Pass [label] only if it is already known — omitting it lets
         * the caller avoid a database read inside the broadcast window.
         */
        fun start(context: Context, alarmId: Long, slotIndex: Int, label: String? = null) {
            val intent = Intent(context, AlarmService::class.java).apply {
                putExtra(AlarmConstants.EXTRA_ALARM_ID, alarmId)
                putExtra(AlarmConstants.EXTRA_SLOT_INDEX, slotIndex)
                if (label != null) putExtra(AlarmConstants.EXTRA_ALARM_LABEL, label)
            }
            try {
                context.startForegroundService(intent)
            } catch (t: Throwable) {
                Log.e(TAG, "startForegroundService was rejected", t)
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, AlarmService::class.java)) }
        }
    }
}
