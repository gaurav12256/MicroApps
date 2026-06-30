package com.periodicalarm.core.database.repository

import com.periodicalarm.core.database.dao.AlarmDao
import com.periodicalarm.core.database.entity.toEntity
import com.periodicalarm.core.database.entity.toModel
import com.periodicalarm.core.model.Alarm
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

internal class DefaultAlarmRepository @Inject constructor(
    private val alarmDao: AlarmDao,
) : AlarmRepository {

    override fun observeAlarms(): Flow<List<Alarm>> =
        alarmDao.observeAll().map { entities -> entities.map { it.toModel() } }

    override suspend fun getAlarm(id: Long): Alarm? =
        alarmDao.getById(id)?.toModel()

    override suspend fun getAllEnabledAlarms(): List<Alarm> =
        alarmDao.getAllEnabled().map { it.toModel() }

    override suspend fun saveAlarm(alarm: Alarm): Long =
        alarmDao.upsert(alarm.toEntity())

    override suspend fun deleteAlarm(id: Long) =
        alarmDao.deleteById(id)

    override suspend fun setAlarmEnabled(id: Long, enabled: Boolean) =
        alarmDao.setEnabled(id, enabled)

    override suspend fun updateNextAlarmTime(id: Long, nextAlarmTime: Long) =
        alarmDao.updateNextAlarmTime(id, nextAlarmTime)
}
