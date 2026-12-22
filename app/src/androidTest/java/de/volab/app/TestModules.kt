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
    val systems = CopyOnWriteArrayList<String>()

    fun reset() {
        systems.clear()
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
        systems += system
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

/**
 * Duel without a real Wi-Fi: games are "announced" in memory and played over loopback sockets (127.0.0.1), so
 * a test can be host or guest against a session running in the test itself.
 */
object TestDuel {
    val hosts = kotlinx.coroutines.flow.MutableStateFlow<List<de.volab.app.duel.net.DuelHost>>(emptyList())
    const val DEVICE_NAME = "Testgerät"

    val discovery = object : de.volab.app.duel.net.DuelDiscovery {
        override suspend fun advertise(port: Int, deviceName: String, extra: Map<String, String>): java.io.Closeable {
            val host = de.volab.app.duel.net.DuelHost(
                "k$port",
                deviceName,
                de.volab.app.duel.protocol.Protocol.VERSION,
                java.net.InetAddress.getLoopbackAddress(),
                port,
                extra["kind"] ?: de.volab.app.duel.net.DuelHost.KIND_DUEL,
                extra["title"].orEmpty(),
                extra["n"]?.toIntOrNull() ?: 0,
            )
            hosts.value = hosts.value + host
            return java.io.Closeable { hosts.value = hosts.value - host }
        }

        override fun browse(): kotlinx.coroutines.flow.Flow<List<de.volab.app.duel.net.DuelHost>> = hosts
    }

    fun reset() {
        hosts.value = emptyList()
    }
}

class TestDuelEnvironment : de.volab.app.duel.android.DuelEnvironment {
    override val discovery = TestDuel.discovery
    override val connector = de.volab.app.duel.net.DuelConnector.Tcp
    override val clock = de.volab.app.duel.net.MonoClock { android.os.SystemClock.elapsedRealtime() }
    override val timing = de.volab.app.duel.net.DuelTiming()

    override fun deviceName() = TestDuel.DEVICE_NAME

    override val appVersion = "test"
}

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [de.volab.app.di.DuelModule::class])
object FakeDuelModule {
    @Provides
    fun environment(): de.volab.app.duel.android.DuelEnvironment = TestDuelEnvironment()
}

/** Codes the fake scanner "reads": a test sends them, the receive screen gets them as if from the camera. */
object TestQr {
    val codes = kotlinx.coroutines.channels.Channel<String>(kotlinx.coroutines.channels.Channel.UNLIMITED)
}

class FakeQrScanner : de.volab.app.share.QrScanner {
    @androidx.compose.runtime.Composable
    override fun Scanner(onCode: (String) -> Unit, modifier: androidx.compose.ui.Modifier) {
        androidx.compose.runtime.LaunchedEffect(Unit) { for (c in TestQr.codes) onCode(c) }
        androidx.compose.foundation.layout.Box(modifier)
    }
}

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [de.volab.app.di.ShareModule::class])
object FakeShareModule {
    @Provides
    fun provideScanner(): de.volab.app.share.QrScanner = FakeQrScanner()
}

/** In-memory WebDAV "server" for the sync tests: no network at all. */
object TestWebDav {
    val files = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
    private val etags = java.util.concurrent.atomic.AtomicInteger()
    private val tags = java.util.concurrent.ConcurrentHashMap<String, String>()
    const val PASSWORD = "test-pass"

    /** Addresses that lead to a login page instead of WebDAV. */
    val loginPages: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** Addresses that answer like WebDAV when VoLab looks for one. */
    val davRoots: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    fun reset() {
        files.clear()
        tags.clear()
        loginPages.clear()
        davRoots.clear()
    }

    val factory = object : de.volab.app.domain.sync.WebDavFactory {
        override fun create(url: String, user: String, password: String, folder: String) = object : de.volab.app.domain.sync.WebDav {
            private fun check() {
                if (url in loginPages) throw de.volab.app.domain.sync.SyncError.NotWebDav()
                if (password != PASSWORD) throw de.volab.app.domain.sync.SyncError.Auth()
            }

            override suspend fun list(): List<de.volab.app.domain.sync.RemoteFile> {
                check()
                if (!files.containsKey("$folder/")) throw de.volab.app.domain.sync.SyncError.NotFound()
                return files.keys.filter { it.startsWith("$folder/") && it != "$folder/" }
                    .map { de.volab.app.domain.sync.RemoteFile(it.removePrefix("$folder/"), tags[it]) }
            }

            override suspend fun get(name: String): ByteArray {
                check()
                return files["$folder/$name"] ?: throw de.volab.app.domain.sync.SyncError.NotFound()
            }

            override suspend fun put(name: String, bytes: ByteArray) {
                check()
                files["$folder/$name"] = bytes
                tags["$folder/$name"] = "e${etags.incrementAndGet()}"
            }

            override suspend fun makeFolder() {
                check()
                files.putIfAbsent("$folder/", ByteArray(0))
            }

            override suspend fun delete(name: String) {
                check()
                files.remove("$folder/$name")
            }

            override suspend fun subfolders(): List<String> {
                check()
                return emptyList()
            }
        }

        override suspend fun findWebDav(urls: List<String>): List<String> = urls.filter { it in davRoots }
    }
}

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [de.volab.app.di.SyncModule::class])
object FakeSyncModule {
    @Provides
    fun provideWebDav(): de.volab.app.domain.sync.WebDavFactory = TestWebDav.factory
}

/** The grown-up check asks for a fixed number in tests, so a test can answer it. */
object TestHurdle {
    const val NUMBER = 354
}

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [de.volab.app.di.HurdleModule::class])
object TestHurdleModule {
    @Provides
    fun provideHurdleNumbers(): de.volab.app.ui.common.HurdleNumbers = de.volab.app.ui.common.HurdleNumbers { TestHurdle.NUMBER }
}
