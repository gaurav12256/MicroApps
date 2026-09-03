package com.periodicalarm.core.model

object AlarmConstants {

    // ── Broadcast actions ────────────────────────────────────────────────────
    const val ACTION_ALARM_FIRE = "com.periodicalarm.ACTION_ALARM_FIRE"

    /** Reminder one hour before a ring. */
    const val ACTION_PRE_ALARM_HOUR = "com.periodicalarm.ACTION_PRE_ALARM_HOUR"

    /** Reminder five minutes before a ring. */
    const val ACTION_PRE_ALARM_SOON = "com.periodicalarm.ACTION_PRE_ALARM_SOON"

    const val ACTION_DISMISS_ALARM = "com.periodicalarm.ACTION_DISMISS_ALARM"

    /** Skip the single upcoming occurrence, keeping the rest of the series. */
    const val ACTION_SKIP_OCCURRENCE = "com.periodicalarm.ACTION_SKIP_OCCURRENCE"

    // ── Intent extras ────────────────────────────────────────────────────────
    const val EXTRA_ALARM_ID = "extra_alarm_id"
    const val EXTRA_ALARM_LABEL = "extra_alarm_label"

    /** Index into [Alarm.ringTimes] identifying which of the day's rings this is. */
    const val EXTRA_SLOT_INDEX = "extra_slot_index"

    // ── Reminder lead times ──────────────────────────────────────────────────
    const val PRE_ALARM_HOUR_OFFSET_MINUTES = 60L
    const val PRE_ALARM_SOON_OFFSET_MINUTES = 5L

    /** Maximum rings per day the UI and scheduler support. */
    const val MAX_TIMES_PER_DAY = 3

    // ── Notification channels ────────────────────────────────────────────────
    const val CHANNEL_ID_ALARM = "channel_alarm"
    const val CHANNEL_ID_PRE_ALARM = "channel_pre_alarm"

    // ── Notification id bases (one id per alarm *per slot*) ──────────────────
    const val NOTIFICATION_ID_PRE_HOUR_BASE = 1_000_000
    const val NOTIFICATION_ID_PRE_SOON_BASE = 1_500_000
    const val NOTIFICATION_ID_ALARM_BASE = 2_000_000

    /** Distinct notification id for a given alarm + slot within a base range. */
    fun notificationId(base: Int, alarmId: Long, slotIndex: Int): Int =
        base + alarmId.toInt() * MAX_TIMES_PER_DAY + slotIndex

    // ── PendingIntent request codes ──────────────────────────────────────────
    // Every (alarm, slot, kind) triple needs its own request code, otherwise
    // AlarmManager and NotificationManager overwrite each other's intents.

    const val RC_KIND_FIRE = 0
    const val RC_KIND_PRE_HOUR = 1
    const val RC_KIND_PRE_SOON = 2
    const val RC_KIND_DISMISS = 3
    const val RC_KIND_FULL_SCREEN = 4
    const val RC_KIND_SKIP = 5
    private const val RC_KIND_COUNT = 6

    /**
     * A collision-free PendingIntent request code.
     *
     * Supports alarm ids up to roughly 119 million, far beyond what an autoincrement
     * primary key will reach on a device.
     */
    fun requestCode(alarmId: Long, slotIndex: Int, kind: Int): Int =
        (alarmId.toInt() * MAX_TIMES_PER_DAY + slotIndex) * RC_KIND_COUNT + kind
}
