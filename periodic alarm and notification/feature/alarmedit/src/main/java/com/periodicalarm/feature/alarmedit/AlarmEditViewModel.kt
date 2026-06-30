package com.periodicalarm.feature.alarmedit

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.periodicalarm.core.alarm.AlarmScheduler
import com.periodicalarm.core.database.repository.AlarmRepository
import com.periodicalarm.core.model.Alarm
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
    val hour: Int = 8,
    val minute: Int = 0,
    /**
     * Number of days to skip between rings.
     *   0 → rings every day
     *   1 → rings every 2nd day
     *   2 → rings every 3rd day
     */
    val gapDays: Int = 0,
    /** Start date as epoch-day. Default = today. First ring = startDate + gapDays + 1. */
    val startDateEpochDay: Long = LocalDate.now().toEpochDay(),
    val label: String = "",
    val isEnabled: Boolean = true,
    val isSaved: Boolean = false,
)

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
                        hour = alarm.hour,
                        minute = alarm.minute,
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

    fun onHourChanged(hour: Int) =
        _uiState.update { it.copy(hour = hour.coerceIn(0, 23)) }

    fun onMinuteChanged(minute: Int) =
        _uiState.update { it.copy(minute = minute.coerceIn(0, 59)) }

    /** gapDays must be >= 0. */
    fun onGapDaysChanged(days: Int) =
        _uiState.update { it.copy(gapDays = days.coerceAtLeast(0)) }

    fun onStartDateChanged(epochDay: Long) =
        _uiState.update { it.copy(startDateEpochDay = epochDay) }

    fun onLabelChanged(label: String) =
        _uiState.update { it.copy(label = label) }

    /** Save or update the alarm in the database, then schedule it. */
    fun saveAlarm() {
        viewModelScope.launch {
            val state = _uiState.value
            val alarm = Alarm(
                id = if (alarmId == NEW_ALARM_ID) 0L else alarmId,
                label = state.label.trim(),
                hour = state.hour,
                minute = state.minute,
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
