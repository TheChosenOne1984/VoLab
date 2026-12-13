package de.volab.app.di

import android.content.Context
import androidx.room.Room
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import de.volab.app.data.db.VoLabDatabase
import de.volab.app.data.repo.Clock
import de.volab.app.data.repo.SystemClock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): VoLabDatabase =
        Room.databaseBuilder(context, VoLabDatabase::class.java, VoLabDatabase.NAME)
            .addMigrations(*VoLabDatabase.MIGRATIONS)
            .build()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ClockModule {
    @Binds
    abstract fun bindClock(impl: SystemClock): Clock
}
