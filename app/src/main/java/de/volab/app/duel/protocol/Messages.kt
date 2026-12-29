package de.volab.app.duel.protocol

import de.volab.app.duel.game.DuelOptions
import de.volab.app.duel.game.DuelResult
import de.volab.app.duel.game.DuelView
import de.volab.app.duel.game.DuelVocab
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Duel protocol (Addendum 02), versioned from day one. Flow:
 * Hello → JoinRequest → JoinAccepted | JoinRejected → ClockPing/ClockPong ×5 → GameSetup → Ready →
 * View (host → guest, after every change) / Answer, Flip (guest → host) → … → GameOver; plus Heartbeat, Leave, Error.
 *
 * No chat, no free text: the only identity is the device name and an avatar number.
 */
object Protocol {
    /** Bump on every incompatible change. Both sides must have the same version. */
    const val VERSION = 1

    /** DNS-SD service type. */
    const val SERVICE_TYPE = "_vokabelduell._tcp"

    /** Largest frame accepted (a game with 2,000 words fits easily). */
    const val MAX_FRAME_BYTES = 1_000_000

    /**
     * Largest frame a host (duel host, share sender) accepts from a device that connected to it (audit M2). Guests
     * and receivers only send short messages (hello, answers, flips, thanks), so anyone in the Wi-Fi gets at most
     * this much in before being turned away.
     */
    const val MAX_PEER_FRAME_BYTES = 16_000

    /** Messages waiting to be handled per connection; more means the other side floods: the connection ends. */
    const val MAX_QUEUED = 256

    const val MAX_VOCAB = 2_000
    const val MAX_TEXT = 200
    const val MAX_DEVICE_NAME = 40

    val json = Json {
        classDiscriminator = "t"
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }
}

@Serializable
sealed interface DuelMessage

@Serializable
@SerialName("hello")
data class Hello(
    val proto: Int,
    val appVersion: String,
    val deviceName: String,
    val avatarId: Int,
    /** Sticker on the avatar (name). Optional: older versions neither send nor read it, so no protocol bump. */
    val badge: String? = null,
) : DuelMessage

/** [resumeToken]: set when a guest comes back after a lost connection (no new confirmation needed). */
@Serializable
@SerialName("join")
data class JoinRequest(val resumeToken: String? = null) : DuelMessage

@Serializable
@SerialName("accepted")
data class JoinAccepted(val resumeToken: String) : DuelMessage

@Serializable
enum class RejectReason { VERSION, DECLINED, BUSY }

@Serializable
@SerialName("rejected")
data class JoinRejected(val reason: RejectReason, val hostProto: Int = Protocol.VERSION) : DuelMessage

/** Clock sync, NTP style: host sends its time, guest answers with its own. */
@Serializable
@SerialName("ping")
data class ClockPing(val seq: Int, val hostTime: Long) : DuelMessage

@Serializable
@SerialName("pong")
data class ClockPong(val seq: Int, val hostTime: Long, val guestTime: Long) : DuelMessage

/** The words of the game travel as texts only: no ids, no learning state. The guest keeps them in memory. */
@Serializable
@SerialName("setup")
data class GameSetup(
    val gameId: Int,
    val options: DuelOptions,
    val vocab: List<DuelVocab>,
    val sourceLocale: String,
    val targetLocale: String,
) : DuelMessage

@Serializable
@SerialName("ready")
data class Ready(val gameId: Int) : DuelMessage

@Serializable
@SerialName("view")
data class ViewUpdate(val gameId: Int, val view: DuelView) : DuelMessage

@Serializable
@SerialName("answer")
data class AnswerMsg(val gameId: Int, val questionId: Int, val answer: String, val reactionMs: Long) : DuelMessage

@Serializable
@SerialName("flip")
data class FlipMsg(val gameId: Int, val card: Int) : DuelMessage

@Serializable
@SerialName("over")
data class GameOver(val gameId: Int, val result: DuelResult) : DuelMessage

@Serializable
@SerialName("hb")
data object Heartbeat : DuelMessage

@Serializable
@SerialName("leave")
data object Leave : DuelMessage

@Serializable
@SerialName("error")
data class ErrorMsg(val code: String) : DuelMessage

// --- Sharing words over Wi-Fi (one sender, many receivers) -------------------------------------

/** Receiver → sender: "please send me the words" (after [Hello]). */
@Serializable
@SerialName("share_ask")
data object ShareAsk : DuelMessage

@Serializable
@SerialName("share_data")
data class ShareData(val pkg: de.volab.app.share.SharePackage) : DuelMessage

/** Receiver → sender: words arrived ([saved]: the receiver kept them). */
@Serializable
@SerialName("share_thanks")
data class ShareThanks(val saved: Boolean) : DuelMessage
