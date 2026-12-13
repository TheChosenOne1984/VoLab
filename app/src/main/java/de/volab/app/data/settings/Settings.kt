package de.volab.app.data.settings

/**
 * Global privacy mode set by the parent. The effective import mode for a learner is the
 * more restrictive of this and the learner's own [de.volab.app.data.db.ImportPermission].
 */
enum class PrivacyMode {
    /** Nothing leaves the device. AI import is disabled. Default. */
    LOCAL_ONLY,

    /** Only recognised text (no image) may be sent to the AI provider. */
    TEXT_ONLY,

    /** The redacted image may be sent to the AI provider. */
    IMAGES_ALLOWED,
}

enum class StudyOrder { SPACED, SEQUENTIAL, RANDOM }

enum class StudyDirection { SRC_TO_TGT, TGT_TO_SRC, MIXED }

/**
 * LISTEN: hands-free – the app reads the word aloud, listens for the answer and moves on by itself.
 * SCRAMBLE: "Buchstabensalat" (tap the letters in order). MATCH and BLITZ are games with their own screens.
 */
enum class AnswerType { FLASHCARD, TYPED, MULTIPLE_CHOICE, SPEECH, LISTEN, SCRAMBLE, MATCH, BLITZ }

data class ProviderConfig(
    val baseUrl: String = DEFAULT_BASE_URL,
    val model: String = DEFAULT_MODEL,
    /** Routers (OpenRouter, EUrouter) only: route only to providers that neither store nor train on data (ZDR). */
    val strictProviderPrivacy: Boolean = true,
) {
    /** Which service the base URL points to, derived from the host (no extra setting to keep in sync). */
    val service: AiService
        get() {
            val host = runCatching { java.net.URI(baseUrl.trim()).host?.lowercase() }.getOrNull() ?: return AiService.OTHER
            fun isHost(domain: String) = host == domain || host.endsWith(".$domain")
            return when {
                isHost("openrouter.ai") -> AiService.OPENROUTER
                isHost("eurouter.ai") -> AiService.EUROUTER
                else -> AiService.OTHER
            }
        }

    val isOpenRouter: Boolean get() = service == AiService.OPENROUTER

    /** A router that forwards to model providers, understands the "provider" routing object and needs a key. */
    val isRouter: Boolean get() = service != AiService.OTHER

    companion object {
        const val DEFAULT_BASE_URL = "https://openrouter.ai/api/v1"
        const val DEFAULT_MODEL = "openai/gpt-5-mini"
        const val EUROUTER_BASE_URL = "https://api.eurouter.ai/api/v1"

        /** Mistral (EU company), served only by EU providers; reads images and supports structured output. */
        const val EUROUTER_MODEL = "mistral-small-4"
    }
}

/** OPENROUTER: openrouter.ai (USA). EUROUTER: eurouter.ai (Netherlands, EU-hosted providers only). */
enum class AiService { OPENROUTER, EUROUTER, OTHER }

data class AppSettings(
    val provider: ProviderConfig = ProviderConfig(),
    val privacyMode: PrivacyMode = PrivacyMode.LOCAL_ONLY,
    /** Parent has read and accepted the AI explanation screen. */
    val aiConsentGiven: Boolean = false,
    /** Parent allows the online (cloud) speech recogniser when on-device recognition is missing. */
    val cloudSpeechAllowed: Boolean = false,
    val ttsRate: Float = 1.0f,
    val ttsAutoPlay: Boolean = true,
    val ignoreArticles: Boolean = true,
    val sessionSize: Int = 20,
    val lastOrder: StudyOrder = StudyOrder.SPACED,
    val lastDirection: StudyDirection = StudyDirection.SRC_TO_TGT,
    val lastAnswerType: AnswerType = AnswerType.FLASHCARD,
    val biometricEnabled: Boolean = false,
)
