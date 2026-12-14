package de.volab.app.ocr

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.ImagePart
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import de.volab.app.Features
import de.volab.app.domain.offline.OnDeviceAiStatus
import de.volab.app.domain.offline.OnDeviceLlm
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow

/**
 * Gemini Nano through the ML Kit GenAI Prompt API. Inference runs in Android's AICore service on the device; the app
 * itself sends nothing. The model download is done by Android (AICore), not by VoLab, so it also works in the
 * `offline` flavor without the INTERNET permission.
 *
 * Every call is wrapped: on devices without AICore the library throws instead of answering, and that must never
 * reach the user (Addendum 01: "builds and runs on devices without AICore").
 */
@Singleton
class MlKitOnDeviceLlm @Inject constructor() : OnDeviceLlm {
    private val model: GenerativeModel? by lazy {
        if (!Features.ON_DEVICE_AI) return@lazy null
        try {
            com.google.mlkit.genai.prompt.Generation.getClient()
        } catch (_: Throwable) {
            null
        }
    }

    override suspend fun status(): OnDeviceAiStatus {
        val m = model ?: return OnDeviceAiStatus.UNSUPPORTED
        return try {
            when (m.checkStatus()) {
                FeatureStatus.AVAILABLE -> OnDeviceAiStatus.READY
                FeatureStatus.DOWNLOADING -> OnDeviceAiStatus.DOWNLOADING
                FeatureStatus.DOWNLOADABLE -> OnDeviceAiStatus.DOWNLOADABLE
                else -> OnDeviceAiStatus.UNSUPPORTED
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            OnDeviceAiStatus.UNSUPPORTED
        }
    }

    override fun download(): Flow<Float?> {
        val m = model ?: return emptyFlow()
        return flow {
            var total = 0L
            m.download().collect { s ->
                when (s) {
                    is DownloadStatus.DownloadStarted -> {
                        total = s.bytesToDownload
                        emit(if (total > 0) 0f else null)
                    }
                    is DownloadStatus.DownloadProgress -> emit(
                        if (total >
                            0
                        ) {
                            (s.totalBytesDownloaded.toFloat() / total).coerceIn(0f, 1f)
                        } else {
                            null
                        },
                    )
                    is DownloadStatus.DownloadFailed -> throw s.e
                    is DownloadStatus.DownloadCompleted -> emit(1f)
                }
            }
        }
    }

    override suspend fun generate(system: String, prompt: String, imageJpeg: ByteArray?): String {
        val m = checkNotNull(model)
        val withSystem = runCatching { m.isSystemPromptAvailable() }.getOrDefault(false)
        val text = if (withSystem) prompt else "$system\n\n$prompt"

        suspend fun ask(image: ByteArray?): String {
            val request = when {
                withSystem && image != null -> generateContentRequest(SystemInstruction(system), ImagePart(image), TextPart(text)) {
                    config()
                }
                withSystem -> generateContentRequest(SystemInstruction(system), TextPart(text)) { config() }
                image != null -> generateContentRequest(ImagePart(image), TextPart(text)) { config() }
                else -> generateContentRequest(TextPart(text)) { config() }
            }
            return m.generateContent(request).candidates.firstOrNull()?.text.orEmpty()
        }
        if (imageJpeg == null) return ask(null)
        // Not every Nano version reads images: try with the picture, then text only.
        return try {
            ask(imageJpeg)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ask(null)
        }
    }

    private fun com.google.mlkit.genai.prompt.GenerateContentRequest.Builder.config() {
        // Copying, not writing: no creativity wanted.
        temperature = 0f
        topK = 1
        maxOutputTokens = MAX_OUTPUT_TOKENS
    }

    private companion object {
        const val MAX_OUTPUT_TOKENS = 1024
    }
}
