package com.periodicalarm.core.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.periodicalarm.core.model.AlarmConstants
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * Full-screen activity shown over the lock screen when an alarm fires.
 *
 * Features:
 *  - Displays over the lock screen and turns the screen on.
 *  - Shows current time, alarm label.
 *  - Swipe UP on the arrow icon to dismiss.
 *  - Dismiss button sends [AlarmConstants.ACTION_DISMISS_ALARM] broadcast.
 *  - Automatically finishes when [AlarmConstants.ACTION_DISMISS_ALARM] is received
 *    (handles the case where the user dismisses from the notification).
 */
class AlarmRingingActivity : ComponentActivity() {

    private val alarmId: Long by lazy {
        intent.getLongExtra(AlarmConstants.EXTRA_ALARM_ID, -1L)
    }
    private val slotIndex: Int by lazy {
        intent.getIntExtra(AlarmConstants.EXTRA_SLOT_INDEX, 0)
    }
    private val alarmLabel: String by lazy {
        intent.getStringExtra(AlarmConstants.EXTRA_ALARM_LABEL) ?: ""
    }

    /** Listens for dismiss broadcast so the activity closes when dismissed from notification. */
    private val dismissReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AlarmConstants.ACTION_DISMISS_ALARM) finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Show over lock screen and turn the screen on.
        // Note: we deliberately do NOT call KeyguardManager.requestDismissKeyguard() here.
        // That method actively requests the system to unlock the device, which on a
        // secure lock screen (PIN/pattern/password/biometric) forces the unlock prompt
        // to appear instead of just displaying the alarm UI over the lock screen.
        // setShowWhenLocked()/setTurnScreenOn() alone are sufficient to show this
        // activity over the lock screen without requiring the user to unlock.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                        WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                        WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                        WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        }

        // Register local receiver so finishing the activity when dismissed from notification
        val filter = IntentFilter(AlarmConstants.ACTION_DISMISS_ALARM)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(dismissReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(dismissReceiver, filter)
        }

        setContent {
            // Force dark theme for the alarm screen — looks better over a dark lock screen
            MaterialTheme(
                colorScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                    dynamicDarkColorScheme(this)
                else
                    androidx.compose.material3.darkColorScheme(),
            ) {
                AlarmRingingScreen(
                    label = alarmLabel,
                    onDismiss = { sendDismissBroadcast() },
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(dismissReceiver)
    }

    /** Broadcast the dismiss action — AlarmReceiver will stop AlarmService. */
    private fun sendDismissBroadcast() {
        val intent = Intent(AlarmConstants.ACTION_DISMISS_ALARM).apply {
            setPackage(packageName)
            putExtra(AlarmConstants.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmConstants.EXTRA_SLOT_INDEX, slotIndex)
        }
        sendBroadcast(intent)
        finish()
    }

    companion object {
        fun createIntent(
            context: Context,
            alarmId: Long,
            slotIndex: Int,
            alarmLabel: String,
        ): Intent =
            Intent(context, AlarmRingingActivity::class.java).apply {
                putExtra(AlarmConstants.EXTRA_ALARM_ID, alarmId)
                putExtra(AlarmConstants.EXTRA_SLOT_INDEX, slotIndex)
                putExtra(AlarmConstants.EXTRA_ALARM_LABEL, alarmLabel)
                // Note: showing over the lock screen and turning the screen on are handled
                // by setShowWhenLocked()/setTurnScreenOn() in onCreate(). There are no
                // equivalent Intent flags — FLAG_SHOW_WHEN_LOCKED/FLAG_TURN_SCREEN_ON are
                // WindowManager.LayoutParams flags and must not be used here.
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NO_USER_ACTION or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
            }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// UI
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun AlarmRingingScreen(
    label: String,
    onDismiss: () -> Unit,
) {
    val now = LocalDateTime.now()
    val timeText = now.format(DateTimeFormatter.ofPattern("hh:mm"))
    val amPm = now.format(DateTimeFormatter.ofPattern("a"))
    val dateText = now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM"))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF1A1A2E)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(32.dp),
        ) {
            // Clock
            Text(
                text = timeText,
                fontSize = 80.sp,
                fontWeight = FontWeight.Thin,
                color = Color.White,
            )
            Text(
                text = amPm,
                fontSize = 28.sp,
                fontWeight = FontWeight.Light,
                color = Color.White.copy(alpha = 0.7f),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = dateText,
                fontSize = 16.sp,
                color = Color.White.copy(alpha = 0.6f),
            )

            Spacer(Modifier.height(40.dp))

            // Alarm label
            if (label.isNotBlank()) {
                Text(
                    text = label,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFFE0BBE4),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(48.dp))
            } else {
                Spacer(Modifier.height(16.dp))
            }

            // Swipe-up-to-dismiss widget
            SwipeUpToDismiss(onDismiss = onDismiss)
        }
    }
}

/**
 * A draggable arrow button.
 * Drag upward at least 120dp to trigger dismiss; releasing short of that snaps back.
 */
@Composable
private fun SwipeUpToDismiss(onDismiss: () -> Unit) {
    val dismissThreshold = 120f        // px offset needed to trigger
    var offsetY by remember { mutableFloatStateOf(0f) }
    var dismissed by remember { mutableStateOf(false) }

    val animatedOffset by animateFloatAsState(
        targetValue = if (dismissed) -300f else offsetY,
        animationSpec = tween(durationMillis = if (dismissed) 300 else 0),
        finishedListener = { if (dismissed) onDismiss() },
        label = "dismiss_offset",
    )
    val alpha by animateFloatAsState(
        targetValue = if (dismissed) 0f else 1f - ((-offsetY) / (dismissThreshold * 1.5f)).coerceIn(0f, 0.6f),
        label = "dismiss_alpha",
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .offset { IntOffset(0, animatedOffset.roundToInt()) }
            .alpha(alpha)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (-offsetY >= dismissThreshold) {
                            dismissed = true
                        } else {
                            offsetY = 0f // snap back
                        }
                    },
                    onDragCancel = { offsetY = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        // Only allow upward drag (negative dragAmount)
                        offsetY = (offsetY + dragAmount).coerceAtMost(0f)
                    },
                )
            },
    ) {
        Text(
            text = "Swipe up to dismiss",
            fontSize = 13.sp,
            color = Color.White.copy(alpha = 0.5f),
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(72.dp)
                .background(Color.White.copy(alpha = 0.15f), shape = CircleShape),
        ) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowUp,
                contentDescription = "Swipe up to dismiss alarm",
                tint = Color.White,
                modifier = Modifier.size(40.dp),
            )
        }
    }
}
