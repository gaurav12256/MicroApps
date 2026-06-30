package com.periodicalarm.core.model

object AlarmConstants {
    const val ACTION_ALARM_FIRE = "com.periodicalarm.ACTION_ALARM_FIRE"
    const val ACTION_PRE_ALARM = "com.periodicalarm.ACTION_PRE_ALARM"
    const val ACTION_DISMISS_ALARM = "com.periodicalarm.ACTION_DISMISS_ALARM"

    /** Skip the imminent (today's) ring but keep future occurrences. Sent from the reminder. */
    const val ACTION_SKIP_TODAY = "com.periodicalarm.ACTION_SKIP_TODAY"

    const val EXTRA_ALARM_ID = "extra_alarm_id"
    const val EXTRA_ALARM_LABEL = "extra_alarm_label"

    /** How many minutes before the alarm to send the reminder notification. */
    const val PRE_ALARM_OFFSET_MINUTES = 5L

    const val CHANNEL_ID_ALARM = "channel_alarm"
    const val CHANNEL_ID_PRE_ALARM = "channel_pre_alarm"

    const val NOTIFICATION_ID_PRE_ALARM_BASE = 1_000_000
    const val NOTIFICATION_ID_ALARM_BASE = 2_000_000
}
