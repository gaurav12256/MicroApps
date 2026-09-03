package com.periodicalarm.core.database.di

import android.content.Context
import androidx.room.Room
import com.periodicalarm.core.database.AlarmDatabase
import com.periodicalarm.core.database.MIGRATION_2_3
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
            // v3 added multiple ring times per alarm. A real migration preserves the
            // alarms of users already running a released build; the destructive fallback
            // only covers downgrades or a corrupt file.
            .addMigrations(MIGRATION_2_3)
            .fallbackToDestructiveMigrationOnDowngrade()
            .build()

    @Provides
    @Singleton
    fun provideAlarmDao(database: AlarmDatabase): AlarmDao = database.alarmDao()
}
