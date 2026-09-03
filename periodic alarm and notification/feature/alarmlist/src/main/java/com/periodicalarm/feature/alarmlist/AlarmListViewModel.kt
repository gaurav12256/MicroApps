package com.periodicalarm.feature.alarmlist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.periodicalarm.core.alarm.AlarmScheduler
import com.periodicalarm.core.database.repository.AlarmRepository
import com.periodicalarm.core.model.Alarm
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface AlarmListUiState {
    data object Loading : AlarmListUiState
    data class Success(val alarms: List<Alarm>) : AlarmListUiState
}

@HiltViewModel
class AlarmListViewModel @Inject constructor(
    private val repository: AlarmRepository,
    private val scheduler: AlarmScheduler,
) : ViewModel() {

    val uiState: StateFlow<AlarmListUiState> = repository.observeAlarms()
        .map { alarms -> AlarmListUiState.Success(alarms) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AlarmListUiState.Loading,
        )

    /** Toggle the enabled/disabled state of an alarm. */
    fun toggleAlarm(alarm: Alarm, enabled: Boolean) {
        viewModelScope.launch {
            repository.setAlarmEnabled(alarm.id, enabled)
            if (enabled) {
                val nextTime = scheduler.schedule(alarm.copy(isEnabled = true))
                repository.updateNextAlarmTime(alarm.id, nextTime)
            } else {
                scheduler.cancel(alarm)
            }
        }
    }

    /** Delete an alarm and cancel its scheduled triggers. */
    fun deleteAlarm(alarm: Alarm) {
        viewModelScope.launch {
            scheduler.cancel(alarm)
            repository.deleteAlarm(alarm.id)
        }
    }

    /**
     * Duplicate an alarm: inserts a copy (new id) so the user can tweak it without
     * losing the original. The copy keeps the same schedule and enabled state, so if
     * it's enabled it needs its own alarm triggers scheduled independently of the source.
     */
    fun duplicateAlarm(alarm: Alarm) {
        viewModelScope.launch {
            val copy = alarm.copy(id = 0L, nextAlarmTime = 0L)
            val newId = repository.saveAlarm(copy)
            if (copy.isEnabled) {
                val saved = copy.copy(id = newId)
                val nextTime = scheduler.schedule(saved)
                repository.updateNextAlarmTime(newId, nextTime)
            }
        }
    }
}
