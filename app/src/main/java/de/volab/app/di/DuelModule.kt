package de.volab.app.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.volab.app.duel.android.AndroidDuelEnvironment
import de.volab.app.duel.android.DuelEnvironment

@Module
@InstallIn(SingletonComponent::class)
abstract class DuelModule {
    @Binds
    abstract fun environment(impl: AndroidDuelEnvironment): DuelEnvironment
}
