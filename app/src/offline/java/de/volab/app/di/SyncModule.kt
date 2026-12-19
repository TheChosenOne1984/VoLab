package de.volab.app.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.volab.app.domain.sync.SyncError
import de.volab.app.domain.sync.WebDav
import de.volab.app.domain.sync.WebDavFactory
import javax.inject.Inject

/**
 * `offline` flavor: no sync (it needs the internet). The UI never offers it ([de.volab.app.Features.SYNC] is
 * false); this binding only keeps the shared code compiling.
 */
class NoWebDavFactory @Inject constructor() : WebDavFactory {
    override fun create(url: String, user: String, password: String, folder: String): WebDav = object : WebDav {
        override suspend fun list() = throw SyncError.Network()

        override suspend fun get(name: String) = throw SyncError.Network()

        override suspend fun put(name: String, bytes: ByteArray) = throw SyncError.Network()

        override suspend fun makeFolder() = throw SyncError.Network()

        override suspend fun delete(name: String) = throw SyncError.Network()

        override suspend fun subfolders(): List<String> = throw SyncError.Network()
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SyncModule {
    @Binds
    abstract fun bindWebDav(impl: NoWebDavFactory): WebDavFactory
}
