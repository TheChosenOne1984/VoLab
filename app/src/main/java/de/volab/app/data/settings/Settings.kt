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
    /** OpenRouter only: route only to providers that neither store nor train on data (ZDR). */
    val strictProviderPrivacy: Boolean = true,
) {
    val isOpenRouter: Boolean
        get() = runCatching { java.net.URI(baseUrl.trim()).host?.lowercase() }.getOrNull()
            ?.let { it == "openrouter.ai" || it.endsWith(".openrouter.ai") } == true

    companion object {
        const val DEFAULT_BASE_URL = "https://openrouter.ai/api/v1"
        const val DEFAULT_MODEL = "openai/gpt-5-mini"
    }
}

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
