package com.periodicalarm.core.database.repository

import com.periodicalarm.core.model.Alarm
import kotlinx.coroutines.flow.Flow

interface AlarmRepository {
    fun observeAlarms(): Flow<List<Alarm>>
    suspend fun getAlarm(id: Long): Alarm?
    suspend fun getAllEnabledAlarms(): List<Alarm>
    suspend fun saveAlarm(alarm: Alarm): Long
    suspend fun deleteAlarm(id: Long)
    suspend fun setAlarmEnabled(id: Long, enabled: Boolean)
    suspend fun updateNextAlarmTime(id: Long, nextAlarmTime: Long)
}
