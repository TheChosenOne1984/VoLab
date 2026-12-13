package de.volab.app.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.volab.app.data.secure.SecretCipher
import de.volab.app.data.secure.TinkSecretCipher

@Module
@InstallIn(SingletonComponent::class)
abstract class SecurityModule {
    @Binds
    abstract fun bindCipher(impl: TinkSecretCipher): SecretCipher
}
