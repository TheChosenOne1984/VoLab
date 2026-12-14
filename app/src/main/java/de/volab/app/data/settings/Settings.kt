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

/**
 * The AI services a parent can set up side by side. Each has its own settings and its own key, so switching is
 * one tap. Only CUSTOM has an editable address (own server, proxies); it may work without a key (home network).
 * [APP] uses no API at all.
 */
enum class AiProfile(val defaultUrl: String, val defaultModel: String) {
    OPENROUTER(ProviderConfig.DEFAULT_BASE_URL, ProviderConfig.DEFAULT_MODEL),
    EUROUTER(ProviderConfig.EUROUTER_BASE_URL, ProviderConfig.EUROUTER_MODEL),
    OPENAI("https://api.openai.com/v1", "gpt-5-mini"),
    CUSTOM("http://192.168.0.10:11434/v1", "llama3.2-vision"),

    /**
     * "Own AI app": no API. A parent hands the redacted photo/text to an installed AI chat app (e.g. ChatGPT with
     * a subscription) and pastes the answer back. VoLab itself sends nothing; no key, no address, no model.
     */
    APP("", ""),
    ;

    val keyRequired: Boolean get() = this != CUSTOM && this != APP
    val urlEditable: Boolean get() = this == CUSTOM

    /** VoLab talks to the service itself (all but [APP]). */
    val usesApi: Boolean get() = this != APP

    fun defaults() = ProviderConfig(defaultUrl, defaultModel)

    companion object {
        /** Which profile an address belongs to (used to adopt settings saved before profiles existed). */
        fun detect(baseUrl: String): AiProfile = when (ProviderConfig(baseUrl).service) {
            AiService.OPENROUTER -> OPENROUTER
            AiService.EUROUTER -> EUROUTER
            AiService.OTHER -> {
                val host = runCatching { java.net.URI(baseUrl.trim()).host?.lowercase() }.getOrNull()
                if (host == "api.openai.com") OPENAI else CUSTOM
            }
        }
    }
}

data class AppSettings(
    /** The AI service the photo import uses. */
    val aiProfile: AiProfile = AiProfile.OPENROUTER,
    /** Settings per AI service (every profile has an entry). */
    val profiles: Map<AiProfile, ProviderConfig> = AiProfile.entries.associateWith { it.defaults() },
    /** Profile that owns settings and key saved before per-service profiles existed (single key "api_key"). */
    val legacyAiProfile: AiProfile = AiProfile.OPENROUTER,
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
    /** First-run flow finished (Addendum 01: no PIN needed, so "has a PIN" no longer means "set up"). */
    val onboardingDone: Boolean = false,
    /** Photo import may use the AI built into the device (Tier 2) when it is there. Nothing leaves the device. */
    val onDeviceAi: Boolean = true,
) {
    /** Settings of the active AI service. */
    val provider: ProviderConfig get() = profiles[aiProfile] ?: aiProfile.defaults()
}
