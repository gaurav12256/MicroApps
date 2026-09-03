package com.periodicalarm.feature.alarmedit

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.periodicalarm.core.model.AlarmTime
import kotlinx.coroutines.flow.filter
import kotlin.math.abs

/**
 * A scrolling "rolling wheel" time picker: three columns of numbers the user flicks
 * through, with the centred row highlighted.
 *
 * Deliberately not the Material clock dial — picking 9:35 PM on a dial takes several
 * fiddly taps, whereas a wheel is one flick per column.
 *
 * @param time      currently selected time
 * @param onChange  called whenever a wheel settles on a new value
 */
@Composable
internal fun WheelTimePicker(
    time: AlarmTime,
    onChange: (AlarmTime) -> Unit,
    modifier: Modifier = Modifier,
    itemHeight: Dp = 48.dp,
) {
    // Each column owns one component of the time and has to merge its value into whatever
    // the other two currently show. That merge must read the *newest* time: a column's
    // scroll listener outlives many recompositions, so merging against the time captured
    // when the listener started is what made setting the minute snap the hour back to its
    // old value, and then setting the hour snap the minute back.
    val latestTime by rememberUpdatedState(time)
    val latestOnChange by rememberUpdatedState(onChange)

    fun commit(next: AlarmTime) {
        if (next != latestTime) latestOnChange(next)
    }

    // 12-hour representation for the wheels: hour 1..12 plus an AM/PM flag.
    val isPm = time.isPm()
    val hour12 = time.hour12()

    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {

        // Selection band behind the centre row
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(itemHeight)
                .background(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                    RoundedCornerShape(12.dp),
                )
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Hours 1–12, wrapping: after 12 comes 1 again, and vice versa.
            Wheel(
                items = HOUR_LABELS,
                selectedIndex = hour12 - 1,
                onSelect = { commit(latestTime.withHour12(it + 1)) },
                itemHeight = itemHeight,
                label = "Hour",
                loop = true,
                modifier = Modifier.width(72.dp),
            )

            Text(
                text = ":",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 2.dp),
            )

            // Minutes 00–59, wrapping: after 59 comes 00 again, and vice versa.
            Wheel(
                items = MINUTE_LABELS,
                selectedIndex = time.minute,
                onSelect = { commit(latestTime.withMinute(it)) },
                itemHeight = itemHeight,
                label = "Minute",
                loop = true,
                modifier = Modifier.width(72.dp),
            )

            // AM / PM — deliberately not looping; there are only two values.
            Wheel(
                items = AM_PM_LABELS,
                selectedIndex = if (isPm) 1 else 0,
                onSelect = { commit(latestTime.withAmPm(it == 1)) },
                itemHeight = itemHeight,
                label = "AM or PM",
                modifier = Modifier
                    .padding(start = 8.dp)
                    .width(72.dp),
            )
        }
    }
}

// Built once rather than on every recomposition — rebuilding a 60-string list while the
// user drags a wheel is pure allocation churn.
private val HOUR_LABELS = (1..12).map { it.toString() }
private val MINUTE_LABELS = (0..59).map { it.toString().padStart(2, '0') }
private val AM_PM_LABELS = listOf("AM", "PM")

/**
 * A single snapping column.
 *
 * One item is shown either side of the selection, shrinking and fading with distance so
 * the centre row reads as "chosen" without needing a hard border.
 *
 * Fade and scale are applied in a [graphicsLayer] block, which reads the scroll position
 * during the draw phase. That keeps a drag off the composition and layout phases entirely:
 * driving font size from the scroll position instead re-measures three text nodes on every
 * frame, which is what made the wheel feel steppy rather than fluid.
 *
 * @param loop when true the column scrolls endlessly, so 59 rolls over to 00 and 12 to 1.
 */
@Composable
private fun Wheel(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    itemHeight: Dp,
    label: String,
    modifier: Modifier = Modifier,
    loop: Boolean = false,
) {
    val visibleRows = 3
    val size = items.size
    val itemPx = with(LocalDensity.current) { itemHeight.toPx() }

    // A looping column lays out many repeats of the list and starts in the middle, so
    // running off either end simply continues into the next repeat.
    val repeats = if (loop) 200 else 1
    val virtualCount = size * repeats
    val lastVirtual = (virtualCount - 1).coerceAtLeast(0)
    val startOffset = if (loop) (repeats / 2) * size else 0

    // The effects below are launched once and outlive many recompositions, so they must
    // never read the callback or the selection captured at launch time.
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestSelectedIndex by rememberUpdatedState(selectedIndex)

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (startOffset + selectedIndex).coerceIn(0, lastVirtual)
    )

    // The centre row is the first visible item shifted by however far we have scrolled
    // into it. Reading firstVisibleItemIndex alone is wrong: it advances as soon as the
    // list moves a single pixel, so the column would report the row above the centre.
    val centeredVirtualIndex by remember(itemPx, lastVirtual) {
        derivedStateOf {
            wheelCenteredVirtualIndex(
                firstVisibleItemIndex = listState.firstVisibleItemIndex,
                firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                itemHeightPx = itemPx,
                lastVirtualIndex = lastVirtual,
            )
        }
    }
    val centeredIndex by remember(size) {
        derivedStateOf { wheelRealIndex(centeredVirtualIndex, size) }
    }

    // Continuous position of the centre of the viewport, in item units. Called from the
    // draw phase only; a fractional value is what lets rows fade and shrink gradually
    // instead of popping between three fixed sizes.
    val centreOffset: () -> Float = {
        listState.firstVisibleItemIndex +
                if (itemPx > 0f) listState.firstVisibleItemScrollOffset / itemPx else 0f
    }

    // Tracks the value this column itself last pushed upward, so the sync effect below
    // can tell "the user turned this wheel" apart from "the value changed elsewhere".
    var lastReported by remember { mutableIntStateOf(selectedIndex) }

    // Commit only once the column has come to rest. Reporting mid-gesture is what made a
    // deliberate 10:30 snap back to a neighbouring value: the half-scrolled index was
    // pushed to the ViewModel, which then scrolled the wheel to that wrong value.
    LaunchedEffect(listState, size) {
        snapshotFlow { listState.isScrollInProgress }
            .filter { !it }
            .collect {
                val target = centeredVirtualIndex
                // Finish the snap ourselves if the gesture ended between two rows. Glide
                // into place rather than teleporting — a hard jump at the end of every
                // flick is read as the wheel stuttering.
                if (listState.firstVisibleItemScrollOffset != 0) {
                    listState.animateScrollToItem(target)
                }
                val value = wheelRealIndex(target, size)
                if (value != latestSelectedIndex) {
                    lastReported = value
                    latestOnSelect(value)
                }
            }
    }

    // React to external changes only (loading an alarm, or the times-per-day list
    // changing). Skipping our own emissions is what breaks the scroll → emit → scroll
    // feedback loop; without this the column fights the value the user just chose.
    LaunchedEffect(selectedIndex) {
        if (selectedIndex == lastReported) return@LaunchedEffect
        if (listState.isScrollInProgress) return@LaunchedEffect
        if (centeredIndex == selectedIndex) return@LaunchedEffect
        // Move within the current repeat so a looping column never jumps repeats.
        val target = wheelSyncTargetIndex(
            centeredVirtualIndex = centeredVirtualIndex,
            centeredIndex = centeredIndex,
            selectedIndex = selectedIndex,
            lastVirtualIndex = lastVirtual,
        )
        // Claim the value before moving: the scroll below ends with a "settled" event,
        // which must not be mistaken for the user having turned this wheel.
        lastReported = selectedIndex
        listState.animateScrollToItem(target)
    }

    LazyColumn(
        state = listState,
        flingBehavior = rememberSnapFlingBehavior(lazyListState = listState),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(vertical = itemHeight),
        modifier = modifier
            .height(itemHeight * visibleRows)
            // The column is a value picker; announce it as one rather than exposing
            // every number as a separate node.
            .clearAndSetSemantics {
                contentDescription = "$label, ${items.getOrNull(selectedIndex).orEmpty()}"
            },
    ) {
        items(count = virtualCount) { virtualIndex ->
            val index = wheelRealIndex(virtualIndex, size)
            // Only the colour depends on which row is centred, and that changes once per
            // row crossed rather than once per frame.
            val isCentered = virtualIndex == centeredVirtualIndex
            Box(
                modifier = Modifier
                    .height(itemHeight)
                    .fillMaxWidth()
                    .graphicsLayer {
                        val distance = abs(virtualIndex - centreOffset()).coerceAtMost(1.6f)
                        val t = distance / 1.6f
                        alpha = lerp(1f, 0.2f, t)
                        val scale = lerp(1f, 0.72f, t)
                        scaleX = scale
                        scaleY = scale
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = items[index],
                    textAlign = TextAlign.Center,
                    // Size and weight are fixed so a drag never re-measures the text;
                    // the centre row is emphasised by scale instead.
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isCentered)
                        MaterialTheme.colorScheme.primary
                    else
                        MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
