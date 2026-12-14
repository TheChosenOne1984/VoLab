package de.volab.app.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.volab.app.domain.ai.OpenAiCompatibleExtractor
import de.volab.app.domain.ai.VocabExtractor

@Module
@InstallIn(SingletonComponent::class)
abstract class AiModule {
    @Binds
    abstract fun bindExtractor(impl: OpenAiCompatibleExtractor): VocabExtractor
}
