package com.periodicalarm.core.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.periodicalarm.core.database.repository.AlarmRepository
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Reschedules all enabled alarms after a device reboot.
 *
 * AlarmManager alarms are cleared when the device is rebooted, so we must
 * re-register them when the system finishes booting.
 */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {

    @Inject lateinit var repository: AlarmRepository
    @Inject lateinit var scheduler: AlarmScheduler

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != "android.intent.action.LOCKED_BOOT_COMPLETED"
        ) return

        scope.launch {
            val enabledAlarms = repository.getAllEnabledAlarms()
            enabledAlarms.forEach { alarm ->
                val nextTime = scheduler.schedule(alarm)
                repository.updateNextAlarmTime(alarm.id, nextTime)
            }
        }
    }
}
