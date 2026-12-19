package de.volab.app.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.volab.app.domain.sync.OkHttpWebDavFactory
import de.volab.app.domain.sync.WebDavFactory

@Module
@InstallIn(SingletonComponent::class)
abstract class SyncModule {
    @Binds
    abstract fun bindWebDav(impl: OkHttpWebDavFactory): WebDavFactory
}
