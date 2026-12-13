package de.volab.app

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import de.volab.app.data.db.VoLabDatabase
import de.volab.app.di.AiModule
import de.volab.app.di.DatabaseModule
import de.volab.app.domain.ai.Extraction
import de.volab.app.domain.ai.ExtractionInput
import de.volab.app.domain.ai.VocabCandidate
import de.volab.app.domain.ai.VocabExtractor
import javax.inject.Singleton

/** Fresh in-memory database for every test. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DatabaseModule::class])
object TestDatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): VoLabDatabase =
        Room.inMemoryDatabaseBuilder(context, VoLabDatabase::class.java).build()
}

/** Tests never touch the network: the AI extractor is a fake with a fixed answer. */
class FakeExtractor : VocabExtractor {
    override suspend fun extract(input: ExtractionInput): Result<Extraction> = Result.success(
        Extraction(listOf(VocabCandidate("Hund", "dog"), VocabCandidate("Katze", "cat")), "de", "en"),
    )

    override suspend fun testConnection(): Result<Unit> = Result.success(Unit)
}

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [AiModule::class])
object FakeAiModule {
    @Provides
    @Singleton
    fun provideExtractor(): VocabExtractor = FakeExtractor()
}
