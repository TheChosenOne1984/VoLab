package de.volab.app.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.volab.app.share.MlKitQrScanner
import de.volab.app.share.QrScanner

@Module
@InstallIn(SingletonComponent::class)
abstract class ShareModule {
    @Binds
    abstract fun qrScanner(impl: MlKitQrScanner): QrScanner
}
