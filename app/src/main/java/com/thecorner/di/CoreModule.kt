package com.thecorner.di

import com.thecorner.core.utils.AppClock
import com.thecorner.core.utils.IdGenerator
import com.thecorner.core.utils.SystemAppClock
import com.thecorner.core.utils.UuidGenerator
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

/**
 * Horloge, générateur d'identifiants et répartiteurs sont injectés plutôt
 * qu'appelés statiquement : c'est ce qui rend la logique métier testable de façon
 * déterministe (dates figées, identifiants prévisibles).
 */
@Module
@InstallIn(SingletonComponent::class)
object CoreModule {

    @Provides
    @Singleton
    fun provideClock(): AppClock = SystemAppClock()

    @Provides
    @Singleton
    fun provideIdGenerator(): IdGenerator = UuidGenerator

    @Provides
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @DefaultDispatcher
    fun provideDefaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(
        @DefaultDispatcher dispatcher: CoroutineDispatcher,
    ): CoroutineScope = CoroutineScope(SupervisorJob() + dispatcher)
}
