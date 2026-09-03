package com.periodicalarm.feature.alarmedit

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.periodicalarm.core.alarm.AlarmScheduler
import com.periodicalarm.core.database.repository.AlarmRepository
import com.periodicalarm.core.model.Alarm
import com.periodicalarm.core.model.AlarmConstants
import com.periodicalarm.core.model.AlarmTime
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** The nav-arg key used to pass an existing alarm's ID to the edit screen. */
const val ALARM_ID_ARG = "alarmId"

/** Sentinel value indicating a new alarm is being created. */
const val NEW_ALARM_ID = -1L

data class AlarmEditUiState(
    val isLoading: Boolean = true,
    /**
     * One entry per ring of the day, in the order shown in the UI.
     * Size is always between 1 and [AlarmConstants.MAX_TIMES_PER_DAY].
     */
    val times: List<AlarmTime> = listOf(AlarmTime(8, 0)),
    /**
     * Number of days to skip between ring days.
     *   0 → rings every day
     *   1 → rings every 2nd day
     *   2 → rings every 3rd day
     */
    val gapDays: Int = 0,
    /** Start date as epoch-day. Default = today. */
    val startDateEpochDay: Long = LocalDate.now().toEpochDay(),
    val label: String = "",
    val isEnabled: Boolean = true,
    val isSaved: Boolean = false,
) {
    val timesPerDay: Int get() = times.size

    /** True when two rings share the same time — saving would silently merge them. */
    val hasDuplicateTimes: Boolean
        get() = times.distinctBy { it.minutesOfDay }.size != times.size
}

@HiltViewModel
class AlarmEditViewModel @Inject constructor(
    private val repository: AlarmRepository,
    private val scheduler: AlarmScheduler,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val alarmId: Long = savedStateHandle.get<Long>(ALARM_ID_ARG) ?: NEW_ALARM_ID

    private val _uiState = MutableStateFlow(AlarmEditUiState())
    val uiState: StateFlow<AlarmEditUiState> = _uiState.asStateFlow()

    init {
        if (alarmId != NEW_ALARM_ID) {
            loadExistingAlarm()
        } else {
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    private fun loadExistingAlarm() {
        viewModelScope.launch {
            val alarm = repository.getAlarm(alarmId)
            if (alarm != null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        times = alarm.ringTimes,
                        gapDays = alarm.gapDays,
                        startDateEpochDay = alarm.startDateEpochDay,
                        label = alarm.label,
                        isEnabled = alarm.isEnabled,
                    )
                }
            } else {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    // -------------------------------------------------------------------------
    // UI events
    // -------------------------------------------------------------------------

    /**
     * Change how many times a day the alarm rings (1–3).
     *
     * Growing the list adds the next unused default time; shrinking drops from the end.
     * Existing choices are always preserved.
     */
    fun onTimesPerDayChanged(count: Int) {
        val target = count.coerceIn(1, AlarmConstants.MAX_TIMES_PER_DAY)
        _uiState.update { state ->
            val current = state.times
            val next = when {
                target == current.size -> current
                target < current.size -> current.take(target)
                else -> {
                    val grown = current.toMutableList()
                    while (grown.size < target) {
                        val candidate = AlarmTime.DEFAULTS
                            .firstOrNull { d -> grown.none { it.minutesOfDay == d.minutesOfDay } }
                            ?: AlarmTime.ofMinutesOfDay(
                                (grown.last().minutesOfDay + 4 * 60) % AlarmTime.MINUTES_PER_DAY
                            )
                        grown += candidate
                    }
                    grown
                }
            }
            state.copy(times = next)
        }
    }

    /** Update the time of a single ring. */
    fun onTimeChanged(index: Int, time: AlarmTime) {
        _uiState.update { state ->
            if (index !in state.times.indices) return@update state
            state.copy(times = state.times.toMutableList().also { it[index] = time })
        }
    }

    /** gapDays must be >= 0. */
    fun onGapDaysChanged(days: Int) =
        _uiState.update { it.copy(gapDays = days.coerceAtLeast(0)) }

    fun onStartDateChanged(epochDay: Long) =
        _uiState.update { it.copy(startDateEpochDay = epochDay) }

    fun onLabelChanged(label: String) =
        _uiState.update { it.copy(label = label) }

    /** Save or update the alarm in the database, then schedule every ring. */
    fun saveAlarm() {
        viewModelScope.launch {
            val state = _uiState.value
            val alarm = Alarm(
                id = if (alarmId == NEW_ALARM_ID) 0L else alarmId,
                label = state.label.trim(),
                times = state.times,
                gapDays = state.gapDays,
                startDateEpochDay = state.startDateEpochDay,
                isEnabled = true,
                nextAlarmTime = 0L,
            )

            val savedId = repository.saveAlarm(alarm)
            val savedAlarm = alarm.copy(id = savedId)

            val nextTime = scheduler.schedule(savedAlarm)
            repository.updateNextAlarmTime(savedId, nextTime)

            _uiState.update { it.copy(isSaved = true) }
        }
    }
}
