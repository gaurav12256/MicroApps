package com.periodicalarm.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.periodicalarm.core.database.dao.AlarmDao
import com.periodicalarm.core.database.entity.AlarmEntity

@Database(
    entities = [AlarmEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class AlarmDatabase : RoomDatabase() {
    abstract fun alarmDao(): AlarmDao
}
