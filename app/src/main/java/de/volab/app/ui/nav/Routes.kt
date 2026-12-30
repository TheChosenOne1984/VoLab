package de.volab.app.ui.nav

import kotlinx.serialization.Serializable

@Serializable
object OnboardingRoute

@Serializable
object HomeRoute

@Serializable
data class LearnerRoute(val learnerId: Long)

@Serializable
data class LanguageRoute(val languageId: Long)

@Serializable
data class LearnSetupRoute(val languageId: Long, val batchId: Long = NO_ID)

/**
 * One learning session. Lists are passed as comma-separated ids to keep the route simple.
 * [vocabIds] (optional) restricts the session to these words, e.g. "repeat mistakes".
 */
@Serializable
data class LearnSessionRoute(
    val languageId: Long,
    val batchIds: String,
    val order: String,
    val direction: String,
    val answerType: String,
    val practiceAll: Boolean = false,
    val vocabIds: String = "",
)

@Serializable
data class GardenRoute(val languageId: Long)

@Serializable
data class StickersRoute(val learnerId: Long)

/** Addendum 02: local duel for this learner (lobby, setup, join, game, result in one screen). */
@Serializable
data class DuelRoute(val learnerId: Long)

/** Pass words of this language to other devices (QR codes or Wi-Fi). */
@Serializable
data class ShareSendRoute(val languageId: Long)

/** Receive words from another device for this learner. */
@Serializable
data class ShareReceiveRoute(val learnerId: Long)

/** SUGGEST: "KI-Vorschläge" – an AI suggests words for a grade and topic (online or on the device). */
enum class ImportSource { CAMERA, GALLERY, CSV, SUGGEST }

@Serializable
data class ImportRoute(
    val languageId: Long,
    val batchId: Long = NO_ID,
    val source: String,
    /** Addendum 01: photo import runs offline unless "Online-KI" was chosen for this import. */
    val online: Boolean = false,
)

@Serializable
object ParentHomeRoute

@Serializable
object ParentLearnersRoute

@Serializable
object ParentProviderRoute

/**
 * Privacy and speech recognition. [packTag]: start downloading this language pack right away,
 * [fromLearning]: opened from the hint in a session – going back locks the parent area again.
 */
@Serializable
data class ParentPrivacyRoute(val packTag: String = "", val fromLearning: Boolean = false)

@Serializable
object ParentDataRoute

@Serializable
object ParentAboutRoute

@Serializable
object ParentManualRoute

@Serializable
object ParentSecurityRoute

const val NO_ID = -1L

fun List<Long>.toIdString() = joinToString(",")

fun String.toIdList(): List<Long> = split(',').mapNotNull { it.trim().toLongOrNull() }

@Serializable
object ParentLearningRoute

/** Show an AI key as a QR code for another device (parent's phone). */
@Serializable
object ParentKeyGiveRoute

/** Scan an AI key from another device's QR code. */
@Serializable
object ParentKeyReceiveRoute

/** Language of the app: German, English or like the device. */
@Serializable
object ParentLanguageRoute

/** Sync of one learner over WebDAV; [NO_ID]: bring a learner from another device. */
@Serializable
data class ParentSyncRoute(val learnerId: Long = NO_ID)
