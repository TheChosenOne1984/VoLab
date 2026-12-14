package de.volab.app.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.volab.app.domain.offline.LanguageIdentifier
import de.volab.app.ocr.MlKitLanguageIdentifier

@Module
@InstallIn(SingletonComponent::class)
abstract class OcrModule {
    @Binds
    abstract fun bindLanguageIdentifier(impl: MlKitLanguageIdentifier): LanguageIdentifier
}
