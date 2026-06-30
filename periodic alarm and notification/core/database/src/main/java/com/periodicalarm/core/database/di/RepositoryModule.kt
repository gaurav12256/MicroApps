package com.periodicalarm.core.database.di

import com.periodicalarm.core.database.repository.AlarmRepository
import com.periodicalarm.core.database.repository.DefaultAlarmRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    internal abstract fun bindAlarmRepository(impl: DefaultAlarmRepository): AlarmRepository
}
