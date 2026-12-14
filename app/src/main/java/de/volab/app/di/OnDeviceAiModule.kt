package de.volab.app.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.volab.app.domain.offline.OnDeviceLlm
import de.volab.app.ocr.MlKitOnDeviceLlm

/** Own module so UI tests can replace the on-device model with a fake (the emulator has no AICore). */
@Module
@InstallIn(SingletonComponent::class)
abstract class OnDeviceAiModule {
    @Binds
    abstract fun bindOnDeviceLlm(impl: MlKitOnDeviceLlm): OnDeviceLlm
}
