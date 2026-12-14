package de.volab.app.domain.ai

import de.volab.app.data.settings.PrivacyMode

/** Why AI import is not available, shown to the user in plain words. */
enum class AiBlockReason { LEARNER_OFF, PRIVACY_LOCAL_ONLY, NO_CONSENT, NO_API_KEY }

sealed interface AiImportMode {
    data class Blocked(val reason: AiBlockReason) : AiImportMode

    data object TextOnly : AiImportMode

    data object Image : AiImportMode
}

object ImportPolicy {
    /**
     * Whether *online* AI may be used for an import. Offline import (Tier 1/2) needs none of this.
     * Every switch must allow it: global privacy mode, the learner's flag, consent and a configured service.
     * Text vs. image follows the global privacy mode.
     */
    fun effective(onlineAllowed: Boolean, privacy: PrivacyMode, consentGiven: Boolean, hasApiKey: Boolean): AiImportMode {
        if (privacy == PrivacyMode.LOCAL_ONLY) return AiImportMode.Blocked(AiBlockReason.PRIVACY_LOCAL_ONLY)
        if (!onlineAllowed) return AiImportMode.Blocked(AiBlockReason.LEARNER_OFF)
        if (!consentGiven) return AiImportMode.Blocked(AiBlockReason.NO_CONSENT)
        if (!hasApiKey) return AiImportMode.Blocked(AiBlockReason.NO_API_KEY)
        return if (privacy == PrivacyMode.IMAGES_ALLOWED) AiImportMode.Image else AiImportMode.TextOnly
    }
}
