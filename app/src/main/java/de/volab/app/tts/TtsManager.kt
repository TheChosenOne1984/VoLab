package de.volab.app.tts

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import dagger.hilt.android.qualifiers.ApplicationContext
import de.volab.app.domain.LanguageSupport
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class TtsAvailability { READY, MISSING_DATA, NOT_SUPPORTED, NO_ENGINE }

/**
 * Wrapper around the system TextToSpeech engine.
 * Privacy: only voices that work offline are selected (no network voices).
 */
@Singleton
class TtsManager @Inject constructor(@ApplicationContext private val context: Context) : Speaker {
    private var tts: TextToSpeech? = null
    private var ready: CompletableDeferred<Boolean>? = null

    /** Utterances someone is waiting for (speakAndWait), completed by the progress listener. */
    private val pending = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val ids = AtomicInteger()
    private val progress = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit

        override fun onDone(utteranceId: String?) = complete(utteranceId)

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = complete(utteranceId)

        override fun onError(utteranceId: String?, errorCode: Int) = complete(utteranceId)

        override fun onStop(utteranceId: String?, interrupted: Boolean) = complete(utteranceId)

        private fun complete(id: String?) {
            id?.let { pending.remove(it)?.complete(Unit) }
        }
    }

    private suspend fun engine(): TextToSpeech? = withContext(Dispatchers.Main) {
        val deferred = ready ?: CompletableDeferred<Boolean>().also { d ->
            ready = d
            tts = TextToSpeech(context.applicationContext) { status -> d.complete(status == TextToSpeech.SUCCESS) }
                .also { it.setOnUtteranceProgressListener(progress) }
        }
        val ok = withTimeoutOrNull(INIT_TIMEOUT_MS) { deferred.await() } ?: false
        if (!ok) {
            // Allow a retry next time (e.g. engine installed meanwhile).
            tts?.shutdown()
            tts = null
            ready = null
        }
        if (ok) tts else null
    }

    suspend fun availability(localeTag: String): TtsAvailability {
        val engine = engine() ?: return TtsAvailability.NO_ENGINE
        return when (engine.isLanguageAvailable(Locale.forLanguageTag(localeTag))) {
            TextToSpeech.LANG_MISSING_DATA -> TtsAvailability.MISSING_DATA
            TextToSpeech.LANG_NOT_SUPPORTED -> TtsAvailability.NOT_SUPPORTED
            else -> if (offlineVoice(engine, localeTag) != null) TtsAvailability.READY else TtsAvailability.MISSING_DATA
        }.let { own ->
            // No voice of its own (Latin): fine if the substitute voice is there.
            val sub = LanguageSupport.voiceSubstitute(localeTag)
            if (own != TtsAvailability.READY && sub != null && offlineVoice(engine, sub) != null) TtsAvailability.READY else own
        }
    }

    /** Speaks [text]; returns false if the language cannot be spoken offline. */
    override suspend fun speak(text: String, localeTag: String, rate: Float): Boolean = start(text, localeTag, rate, nextId())

    /**
     * Speaks [text] and suspends until it has been spoken (or failed / was stopped).
     * Returns false if nothing could be spoken. Cancelling the caller stops the speech.
     */
    override suspend fun speakAndWait(text: String, localeTag: String, rate: Float): Boolean {
        val id = nextId()
        val done = CompletableDeferred<Unit>()
        pending[id] = done
        if (!start(text, localeTag, rate, id)) {
            pending.remove(id)
            return false
        }
        // Safety net in case an engine never reports completion.
        val timeoutMs = 4_000L + (text.length * 200L / rate.coerceAtLeast(0.5f)).toLong()
        try {
            withTimeoutOrNull(timeoutMs) { done.await() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) { tts?.stop() }
            throw e
        } finally {
            pending.remove(id)
        }
        return true
    }

    private fun nextId() = "volab-${ids.incrementAndGet()}"

    private suspend fun start(text: String, localeTag: String, rate: Float, id: String): Boolean {
        val engine = engine() ?: return false
        val voice = offlineVoice(engine, localeTag)
            ?: LanguageSupport.voiceSubstitute(localeTag)?.let { offlineVoice(engine, it) }
            ?: return false
        return withContext(Dispatchers.Main) {
            engine.voice = voice
            engine.setSpeechRate(rate)
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS
        }
    }

    override fun stop() {
        tts?.stop()
    }

    private fun offlineVoice(engine: TextToSpeech, localeTag: String): Voice? {
        val wanted = Locale.forLanguageTag(localeTag)
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        return voices
            .filter { it.locale.language == wanted.language }
            .filter { !it.isNetworkConnectionRequired }
            .filter { TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty() }
            .sortedWith(
                compareByDescending<Voice> {
                    it.locale.country == wanted.country ||
                        wanted.country.isEmpty() &&
                        it.locale == engine.defaultVoice?.locale
                }
                    .thenByDescending { it.quality }
                    .thenBy { it.latency },
            )
            .firstOrNull()
    }

    /** Opens the system TTS settings so voice data can be installed. */
    fun openSystemTtsSettings(context: Context) {
        val intents = listOf(
            Intent("com.android.settings.TTS_SETTINGS"),
            Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA),
        )
        for (intent in intents) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
                // try the next one
            }
        }
    }

    private companion object {
        const val INIT_TIMEOUT_MS = 5_000L
    }
}
