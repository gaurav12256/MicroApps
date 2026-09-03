package com.periodicalarm.feature.alarmedit

import com.periodicalarm.core.model.AlarmTime
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Regression tests for the wheel picker's index math.
 *
 * These cover the two reported misbehaviours directly: setting 10:30 landing on 10:25 or
 * 9:30. Both came from a column mis-reading which row was in its centre.
 */
class WheelMathTest {

    private val minuteCount = 60
    private val hourCount = 12
    private val itemPx = 100f

    // ---------------------------------------------------------------------
    // Endless wrap-around
    // ---------------------------------------------------------------------

    @Test
    fun `minute column wraps from 59 to 00`() {
        // One past minute 59 is minute 00 again, not a dead end.
        assertEquals(0, wheelRealIndex(60, minuteCount))
        assertEquals(1, wheelRealIndex(61, minuteCount))
        assertEquals(59, wheelRealIndex(59, minuteCount))
    }

    @Test
    fun `minute column wraps backwards from 00 to 59`() {
        assertEquals(59, wheelRealIndex(-1, minuteCount))
        assertEquals(58, wheelRealIndex(-2, minuteCount))
    }

    @Test
    fun `hour column wraps from 12 back to 1`() {
        // Hour rows are 0-based: row 11 renders "12", so row 12 must render "1" again.
        assertEquals(11, wheelRealIndex(11, hourCount))
        assertEquals(0, wheelRealIndex(12, hourCount))
        assertEquals(1, wheelRealIndex(13, hourCount))
    }

    @Test
    fun `hour column wraps backwards from 1 to 12`() {
        assertEquals(11, wheelRealIndex(-1, hourCount))
    }

    @Test
    fun `wrap is stable across many repeats`() {
        // Deep into the virtual list the mapping must still hold.
        assertEquals(30, wheelRealIndex(6000 + 30, minuteCount))
        assertEquals(30, wheelRealIndex(6060 + 30, minuteCount))
    }

    // ---------------------------------------------------------------------
    // Centre-row detection — the actual bug
    // ---------------------------------------------------------------------

    @Test
    fun `settled column reports the row it is parked on`() {
        val centre = wheelCenteredVirtualIndex(
            firstVisibleItemIndex = 30,
            firstVisibleItemScrollOffset = 0,
            itemHeightPx = itemPx,
            lastVirtualIndex = 11_999,
        )
        assertEquals(30, centre)
    }

    @Test
    fun `a few pixels of scroll does not shift the reported row`() {
        // This is the 10-30-becomes-9-30 bug: firstVisibleItemIndex advances on the first
        // pixel of movement, so without rounding the offset the column reported one row off.
        val centre = wheelCenteredVirtualIndex(
            firstVisibleItemIndex = 30,
            firstVisibleItemScrollOffset = 8,
            itemHeightPx = itemPx,
            lastVirtualIndex = 11_999,
        )
        assertEquals(30, centre)
    }

    @Test
    fun `scrolling just under half a row still reports the current row`() {
        val centre = wheelCenteredVirtualIndex(
            firstVisibleItemIndex = 30,
            firstVisibleItemScrollOffset = 49,
            itemHeightPx = itemPx,
            lastVirtualIndex = 11_999,
        )
        assertEquals(30, centre)
    }

    @Test
    fun `scrolling past half a row reports the next row`() {
        val centre = wheelCenteredVirtualIndex(
            firstVisibleItemIndex = 30,
            firstVisibleItemScrollOffset = 76,
            itemHeightPx = itemPx,
            lastVirtualIndex = 11_999,
        )
        assertEquals(31, centre)
    }

    @Test
    fun `centre row is clamped inside the list`() {
        val centre = wheelCenteredVirtualIndex(
            firstVisibleItemIndex = 1,
            firstVisibleItemScrollOffset = 90,
            itemHeightPx = itemPx,
            lastVirtualIndex = 1,
        )
        assertEquals(1, centre)
    }

    @Test
    fun `zero item height does not divide by zero`() {
        val centre = wheelCenteredVirtualIndex(
            firstVisibleItemIndex = 5,
            firstVisibleItemScrollOffset = 40,
            itemHeightPx = 0f,
            lastVirtualIndex = 100,
        )
        assertEquals(5, centre)
    }

    // ---------------------------------------------------------------------
    // External sync
    // ---------------------------------------------------------------------

    @Test
    fun `external change moves within the current repeat`() {
        // Sitting on minute 30 at virtual 6030, asked to show minute 45.
        // The column must step to 6045, not jump back to the middle repeat.
        val target = wheelSyncTargetIndex(
            centeredVirtualIndex = 6030,
            centeredIndex = 30,
            selectedIndex = 45,
            lastVirtualIndex = 11_999,
        )
        assertEquals(6045, target)
    }

    @Test
    fun `external change backwards stays in the current repeat`() {
        val target = wheelSyncTargetIndex(
            centeredVirtualIndex = 6030,
            centeredIndex = 30,
            selectedIndex = 5,
            lastVirtualIndex = 11_999,
        )
        assertEquals(6005, target)
    }

    @Test
    fun `sync target is clamped inside the list`() {
        val target = wheelSyncTargetIndex(
            centeredVirtualIndex = 1,
            centeredIndex = 0,
            selectedIndex = 59,
            lastVirtualIndex = 59,
        )
        assertEquals(59, target)
    }

    @Test
    fun `sync target round trips through the real index`() {
        // Whatever row we scroll to must still render the value that was asked for.
        val target = wheelSyncTargetIndex(
            centeredVirtualIndex = 6030,
            centeredIndex = 30,
            selectedIndex = 45,
            lastVirtualIndex = 11_999,
        )
        assertEquals(45, wheelRealIndex(target, minuteCount))
    }

    // ---------------------------------------------------------------------
    // Merging one column's value into the current time
    //
    // The reported bug: choosing 10:41 fell back to 9:00, and fixing the hour then reset
    // the minute to an older value. Each column only owns one component, so turning it
    // must leave the other two exactly as they are.
    // ---------------------------------------------------------------------

    @Test
    fun `changing the hour keeps the minute and the meridiem`() {
        val start = AlarmTime(22, 41) // 10:41 PM
        assertEquals(AlarmTime(21, 41), start.withHour12(9))
        assertEquals(AlarmTime(22, 41), start.withHour12(10))
    }

    @Test
    fun `changing the minute keeps the hour and the meridiem`() {
        val start = AlarmTime(22, 25) // 10:25 PM
        assertEquals(AlarmTime(22, 41), start.withMinute(41))
        assertEquals(AlarmTime(22, 0), start.withMinute(0))
    }

    @Test
    fun `changing the meridiem keeps the hour and the minute`() {
        assertEquals(AlarmTime(22, 41), AlarmTime(10, 41).withAmPm(isPm = true))
        assertEquals(AlarmTime(10, 41), AlarmTime(22, 41).withAmPm(isPm = false))
    }

    @Test
    fun `setting hour then minute lands on the requested time`() {
        // Replays the exact reported sequence against a fresh 8-00 AM default: each step
        // merges into the result of the previous one, so nothing is lost along the way.
        var time = AlarmTime(8, 0)
        time = time.withHour12(10)
        time = time.withMinute(41)
        time = time.withAmPm(isPm = true)
        assertEquals(AlarmTime(22, 41), time)
        assertEquals("10:41 PM", time.toDisplay())
    }

    @Test
    fun `setting minute then hour lands on the requested time`() {
        // The reverse order has to work too — the columns are independent.
        var time = AlarmTime(8, 0)
        time = time.withMinute(41)
        time = time.withAmPm(isPm = true)
        time = time.withHour12(10)
        assertEquals(AlarmTime(22, 41), time)
    }

    @Test
    fun `hour 12 rows map onto midnight and noon`() {
        // Row "12" is hour 0 in the morning and hour 12 in the afternoon.
        assertEquals(AlarmTime(0, 30), AlarmTime(8, 30).withHour12(12))
        assertEquals(AlarmTime(12, 30), AlarmTime(20, 30).withHour12(12))
    }

    @Test
    fun `twelve-hour display of midnight and noon is stable`() {
        assertEquals(12, AlarmTime(0, 0).hour12())
        assertEquals(12, AlarmTime(12, 0).hour12())
        assertEquals(false, AlarmTime(0, 0).isPm())
        assertEquals(true, AlarmTime(12, 0).isPm())
        assertEquals(true, AlarmTime(23, 59).isPm())
    }

    @Test
    fun `every wheel combination round trips`() {
        // No combination of the three columns may produce an out-of-range time.
        for (hour12 in 1..12) {
            for (minute in listOf(0, 1, 25, 41, 59)) {
                for (isPm in listOf(false, true)) {
                    val time = alarmTimeOf(hour12, minute, isPm)
                    assertEquals(hour12, time.hour12())
                    assertEquals(minute, time.minute)
                    assertEquals(isPm, time.isPm())
                    assertEquals(true, time.hour in 0..23)
                }
            }
        }
    }
}
