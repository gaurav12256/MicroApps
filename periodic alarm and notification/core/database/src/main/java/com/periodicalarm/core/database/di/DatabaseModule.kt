package com.periodicalarm.core.database.di

import android.content.Context
import androidx.room.Room
import com.periodicalarm.core.database.AlarmDatabase
import com.periodicalarm.core.database.dao.AlarmDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideAlarmDatabase(@ApplicationContext context: Context): AlarmDatabase =
        Room.databaseBuilder(
            context,
            AlarmDatabase::class.java,
            "alarm_database",
        )
            // Schema changed in v2 (added gap_days, start_date_epoch_day).
            // Destructive migration is acceptable here — no production data exists yet.
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    @Singleton
    fun provideAlarmDao(database: AlarmDatabase): AlarmDao = database.alarmDao()
}
