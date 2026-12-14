package de.volab.app.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import de.volab.app.domain.ai.Extraction
import de.volab.app.domain.ai.ExtractionError
import de.volab.app.domain.ai.ExtractionInput
import de.volab.app.domain.ai.VocabExtractor
import javax.inject.Inject

/**
 * `offline` flavor: no online AI is compiled in (no OkHttp, no INTERNET permission). The UI never offers it
 * ([de.volab.app.Features.ONLINE_AI] is false); this binding only keeps the shared code compiling.
 */
class NoOnlineExtractor @Inject constructor() : VocabExtractor {
    override suspend fun extract(input: ExtractionInput): Result<Extraction> = Result.failure(ExtractionError.NoNetwork())

    override suspend fun testConnection(): Result<Unit> = Result.failure(ExtractionError.NoNetwork())
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AiModule {
    @Binds
    abstract fun bindExtractor(impl: NoOnlineExtractor): VocabExtractor
}
