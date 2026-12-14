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
import de.volab.app.di.OnDeviceAiModule
import de.volab.app.di.VoiceModule
import de.volab.app.domain.ai.Extraction
import de.volab.app.domain.ai.ExtractionInput
import de.volab.app.domain.ai.VocabCandidate
import de.volab.app.domain.ai.VocabExtractor
import de.volab.app.domain.offline.OnDeviceAiStatus
import de.volab.app.domain.offline.OnDeviceLlm
import de.volab.app.speech.AnswerListener
import de.volab.app.speech.OnDeviceStatus
import de.volab.app.speech.SpeechResult
import de.volab.app.tts.Speaker
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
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

/**
 * Fake voice: records what would be spoken and answers "listen" from a queue, so the
 * hands-free mode can be tested without speaker, microphone or a speech service.
 * An empty queue means "nothing heard".
 */
object FakeVoice : Speaker, AnswerListener {
    val spoken = CopyOnWriteArrayList<String>()
    val answers = ConcurrentLinkedQueue<SpeechResult>()

    /** On-device status per language; missing = installed. */
    val status = java.util.concurrent.ConcurrentHashMap<String, OnDeviceStatus>()
    val downloads = CopyOnWriteArrayList<String>()

    /** When set, "listen" waits for it, so a test can look at the screen while the app is listening. */
    @Volatile var listenGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    fun reset() {
        spoken.clear()
        answers.clear()
        downloads.clear()
        status.clear()
        listenGate = null
    }

    override suspend fun speak(text: String, localeTag: String, rate: Float) = true.also { spoken += text }

    override suspend fun speakAndWait(text: String, localeTag: String, rate: Float) = true.also { spoken += text }

    override fun stop() = Unit

    override fun anyRecognizerAvailable() = true

    override fun onDeviceAvailable() = true

    override suspend fun listen(localeTag: String, cloudAllowed: Boolean): SpeechResult {
        listenGate?.await()
        return answers.poll() ?: SpeechResult.NothingHeard
    }

    override suspend fun onDeviceStatus(localeTag: String) = status[localeTag] ?: OnDeviceStatus.INSTALLED

    override suspend fun downloadLanguagePack(localeTag: String) = true.also {
        downloads += localeTag
        status[localeTag] = OnDeviceStatus.DOWNLOADING
    }
}

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [VoiceModule::class])
object FakeVoiceModule {
    @Provides
    fun speaker(): Speaker = FakeVoice

    @Provides
    fun listener(): AnswerListener = FakeVoice
}

/**
 * Fake Gemini Nano (the emulator has no AICore). Default: not available, so the other tests see plain Tier 1.
 * [gate] lets a test look at the "AI is reading" screen before the answer arrives.
 */
object FakeOnDeviceAi : OnDeviceLlm {
    @Volatile var status = OnDeviceAiStatus.UNSUPPORTED

    @Volatile var answer: String = ""

    @Volatile var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    val prompts = CopyOnWriteArrayList<String>()

    fun reset() {
        status = OnDeviceAiStatus.UNSUPPORTED
        answer = ""
        gate = null
        prompts.clear()
    }

    override suspend fun status() = status

    override fun download(): kotlinx.coroutines.flow.Flow<Float?> = kotlinx.coroutines.flow.flow {
        emit(0.5f)
        status = OnDeviceAiStatus.READY
        emit(1f)
    }

    override suspend fun generate(system: String, prompt: String, imageJpeg: ByteArray?): String {
        prompts += prompt
        gate?.await()
        return answer
    }
}

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [OnDeviceAiModule::class])
object FakeOnDeviceAiModule {
    @Provides
    fun provideOnDeviceLlm(): OnDeviceLlm = FakeOnDeviceAi
}
