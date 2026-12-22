package de.volab.app.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.volab.app.ui.common.HurdleNumbers
import kotlin.random.Random

/** Random three-digit numbers for the grown-up check (tests replace this with a fixed number). */
@Module
@InstallIn(SingletonComponent::class)
object HurdleModule {
    @Provides
    fun provideHurdleNumbers(): HurdleNumbers = HurdleNumbers { Random.nextInt(100, 1000) }
}
