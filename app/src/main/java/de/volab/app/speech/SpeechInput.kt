package de.volab.app.speech

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class RecognizerKind { ON_DEVICE, CLOUD }

sealed interface SpeechResult {
    /** N-best list, best first. */
    data class Heard(val alternatives: List<String>, val kind: RecognizerKind) : SpeechResult

    data object NothingHeard : SpeechResult

    /** On-device recognition is not possible and the parent has not allowed the cloud recogniser. */
    data object LocalUnavailable : SpeechResult

    data object NoRecognizer : SpeechResult

    data object NoPermission : SpeechResult

    data class Failed(val code: Int) : SpeechResult
}

/**
 * Speech answers. Prefers on-device recognition (API 31+; language support checked on API 33+).
 * The cloud recogniser (the system's default service, usually Google) is used only if
 * [cloudAllowed] is true, i.e. the parent explicitly allowed it.
 */
@Singleton
class SpeechInput @Inject constructor(@ApplicationContext private val context: Context) : AnswerListener {
    override fun anyRecognizerAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context) || onDeviceAvailable()

    override fun onDeviceAvailable(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    override suspend fun listen(localeTag: String, cloudAllowed: Boolean): SpeechResult = withContext(Dispatchers.Main) {
        if (ContextCompat.checkSelfPermission(context, android.Manifest.permission.RECORD_AUDIO) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return@withContext SpeechResult.NoPermission
        }
        if (onDeviceAvailable() && onDeviceSupports(localeTag)) {
            val r = recognize(localeTag, RecognizerKind.ON_DEVICE)
            val languageProblem = r is SpeechResult.Failed && r.code in LANGUAGE_ERRORS
            if (!languageProblem) return@withContext r
        }
        when {
            !SpeechRecognizer.isRecognitionAvailable(context) && !onDeviceAvailable() -> SpeechResult.NoRecognizer
            !cloudAllowed -> SpeechResult.LocalUnavailable
            !SpeechRecognizer.isRecognitionAvailable(context) -> SpeechResult.NoRecognizer
            else -> recognize(localeTag, RecognizerKind.CLOUD)
        }
    }

    /** API 33+: asks the on-device service whether the language is installed; triggers a download if supported. */
    private suspend fun onDeviceSupports(localeTag: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true // try and fall back on error
        return withTimeoutOrNull(3_000) { checkSupport33(localeTag) } ?: true
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun checkSupport33(localeTag: String): Boolean = suspendCancellableCoroutine { cont ->
        val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        val intent = recognizeIntent(localeTag)
        recognizer.checkRecognitionSupport(
            intent,
            ContextCompat.getMainExecutor(context),
            object : RecognitionSupportCallback {
                override fun onSupportResult(support: RecognitionSupport) {
                    val lang = localeTag.substringBefore('-')
                    fun List<String>.has() = any { it.substringBefore('-').equals(lang, ignoreCase = true) }
                    val installed = support.installedOnDeviceLanguages.has()
                    if (!installed && support.supportedOnDeviceLanguages.has()) {
                        // Ask the system to fetch the language pack for next time.
                        runCatching { recognizer.triggerModelDownload(intent) }
                    }
                    recognizer.destroy()
                    if (cont.isActive) cont.resume(installed)
                }

                override fun onError(error: Int) {
                    recognizer.destroy()
                    if (cont.isActive) cont.resume(false)
                }
            },
        )
        cont.invokeOnCancellation { recognizer.destroy() }
    }

    private suspend fun recognize(localeTag: String, kind: RecognizerKind): SpeechResult = suspendCancellableCoroutine { cont ->
        val recognizer = if (kind == RecognizerKind.ON_DEVICE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context)
        }
        fun finish(result: SpeechResult) {
            recognizer.destroy()
            if (cont.isActive) cont.resume(result)
        }
        recognizer.setRecognitionListener(
            object : RecognitionListener {
                override fun onResults(results: Bundle?) {
                    val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }
                    finish(if (list.isEmpty()) SpeechResult.NothingHeard else SpeechResult.Heard(list, kind))
                }

                override fun onError(error: Int) {
                    finish(
                        when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechResult.NothingHeard
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechResult.NoPermission
                            else -> SpeechResult.Failed(error)
                        },
                    )
                }

                override fun onReadyForSpeech(params: Bundle?) = Unit

                override fun onBeginningOfSpeech() = Unit

                override fun onRmsChanged(rmsdB: Float) = Unit

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() = Unit

                override fun onPartialResults(partialResults: Bundle?) = Unit

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            },
        )
        recognizer.startListening(recognizeIntent(localeTag, preferOffline = true))
        cont.invokeOnCancellation {
            recognizer.cancel()
            recognizer.destroy()
        }
    }

    private fun recognizeIntent(localeTag: String, preferOffline: Boolean = false) =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            if (preferOffline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }

    private companion object {
        /** ERROR_LANGUAGE_NOT_SUPPORTED (12), ERROR_LANGUAGE_UNAVAILABLE (13), ERROR_SERVER_DISCONNECTED (11). */
        val LANGUAGE_ERRORS = setOf(11, 12, 13)
    }
}
