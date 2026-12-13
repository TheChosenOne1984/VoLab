package de.volab.app.domain.ai

import de.volab.app.data.db.ImportPermission
import de.volab.app.data.settings.PrivacyMode

/** Why AI import is not available, shown to the user in plain words. */
enum class AiBlockReason { LEARNER_OFF, PRIVACY_LOCAL_ONLY, NO_CONSENT, NO_API_KEY }

sealed interface AiImportMode {
    data class Blocked(val reason: AiBlockReason) : AiImportMode

    data object TextOnly : AiImportMode

    data object Image : AiImportMode
}

object ImportPolicy {
    /** The stricter of learner permission and global privacy mode wins. */
    fun effective(
        learner: ImportPermission,
        privacy: PrivacyMode,
        consentGiven: Boolean,
        hasApiKey: Boolean,
    ): AiImportMode {
        if (privacy == PrivacyMode.LOCAL_ONLY) return AiImportMode.Blocked(AiBlockReason.PRIVACY_LOCAL_ONLY)
        if (learner == ImportPermission.OFF) return AiImportMode.Blocked(AiBlockReason.LEARNER_OFF)
        if (!consentGiven) return AiImportMode.Blocked(AiBlockReason.NO_CONSENT)
        if (!hasApiKey) return AiImportMode.Blocked(AiBlockReason.NO_API_KEY)
        val imageAllowed = learner == ImportPermission.IMAGE && privacy == PrivacyMode.IMAGES_ALLOWED
        return if (imageAllowed) AiImportMode.Image else AiImportMode.TextOnly
    }
}
