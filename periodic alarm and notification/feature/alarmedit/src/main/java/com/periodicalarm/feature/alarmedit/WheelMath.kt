package com.periodicalarm.feature.alarmedit

import com.periodicalarm.core.model.AlarmTime
import kotlin.math.roundToInt

/**
 * Index arithmetic for the rolling [WheelTimePicker] columns.
 *
 * Kept as pure functions, separate from the composable, because this is where the picker
 * previously went wrong: a column that mis-identifies its centre row reports the wrong
 * value and then gets scrolled to it, so a deliberate 10:30 would land on 10:25 or 9:30.
 * Pure functions make that math directly testable without an emulator.
 */

/**
 * Map a position in the virtual (repeated) list back onto the real value list.
 *
 * This is what makes a column endless: virtual index 60 of a 60-entry minute column is
 * minute 00 again, and index -1 is minute 59.
 */
internal fun wheelRealIndex(virtualIndex: Int, size: Int): Int {
    if (size <= 0) return 0
    return ((virtualIndex % size) + size) % size
}

/**
 * Identify the row sitting in the centre of a column.
 *
 * [firstVisibleItemIndex] alone is not enough: it advances the moment the list scrolls a
 * single pixel, which would report the row *above* the centre for most of a gesture. The
 * scroll offset into that item has to be rounded to the nearest whole row as well.
 *
 * @param itemHeightPx height of one row in pixels; must be positive.
 */
internal fun wheelCenteredVirtualIndex(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    itemHeightPx: Float,
    lastVirtualIndex: Int,
): Int {
    if (lastVirtualIndex <= 0) return 0
    val shift = if (itemHeightPx > 0f) (firstVisibleItemScrollOffset / itemHeightPx).roundToInt() else 0
    return (firstVisibleItemIndex + shift).coerceIn(0, lastVirtualIndex)
}

/**
 * Virtual index to scroll to when the value changes from outside the column.
 *
 * The move is expressed relative to where the column currently sits so an endless column
 * shifts within its current repeat instead of teleporting back to the middle repeat.
 */
internal fun wheelSyncTargetIndex(
    centeredVirtualIndex: Int,
    centeredIndex: Int,
    selectedIndex: Int,
    lastVirtualIndex: Int,
): Int {
    if (lastVirtualIndex <= 0) return 0
    return (centeredVirtualIndex - centeredIndex + selectedIndex).coerceIn(0, lastVirtualIndex)
}

// ─────────────────────────────────────────────────────────────────────────────
// 12-hour <-> 24-hour conversion
//
// Each column of the picker owns exactly one component of the time, so it has to merge
// its own value into whatever the other two columns currently show. Doing that merge
// against a stale copy of the time is what made choosing the minute reset the hour (and
// choosing the hour reset the minute), so the merge lives here and is tested directly.
// ─────────────────────────────────────────────────────────────────────────────

/** 1..12, as shown in the hour column. Both 00:xx and 12:xx display as 12. */
internal fun AlarmTime.hour12(): Int = if (hour % 12 == 0) 12 else hour % 12

/** True for 12:00 through 23:59. */
internal fun AlarmTime.isPm(): Boolean = hour >= 12

/** Build a 24-hour time from the three wheel values. */
internal fun alarmTimeOf(hour12: Int, minute: Int, isPm: Boolean): AlarmTime {
    val base = if (hour12 == 12) 0 else hour12
    return AlarmTime(hour = if (isPm) base + 12 else base, minute = minute)
}

/** Replace only the hour, keeping the minute and AM/PM of this time. */
internal fun AlarmTime.withHour12(hour12: Int): AlarmTime =
    alarmTimeOf(hour12 = hour12, minute = minute, isPm = isPm())

/** Replace only the minute, keeping the hour and AM/PM of this time. */
internal fun AlarmTime.withMinute(minute: Int): AlarmTime =
    alarmTimeOf(hour12 = hour12(), minute = minute, isPm = isPm())

/** Replace only AM/PM, keeping the hour and minute of this time. */
internal fun AlarmTime.withAmPm(isPm: Boolean): AlarmTime =
    alarmTimeOf(hour12 = hour12(), minute = minute, isPm = isPm)
