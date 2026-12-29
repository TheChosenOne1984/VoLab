package de.volab.app.duel.session

import de.volab.app.domain.game.Sticker
import de.volab.app.duel.game.DuelOptions
import de.volab.app.duel.game.DuelResult
import de.volab.app.duel.game.DuelView
import de.volab.app.duel.game.DuelVocab
import de.volab.app.duel.net.MonoClock
import kotlinx.coroutines.flow.StateFlow

/**
 * The other player as shown in the UI: device name, avatar and the sticker worn on it, nothing else (no accounts, no
 * free text).
 */
data class Peer(val deviceName: String, val avatarId: Int, val badge: Sticker? = null)

/** A game prepared by the host: word texts and options only (no database ids, no learning state). */
data class DuelGame(val options: DuelOptions, val vocab: List<DuelVocab>, val sourceLocale: String, val targetLocale: String)

enum class EndReason { SELF_LEFT, PEER_LEFT, LOST, VERSION, DECLINED, BUSY, PROTOCOL, NETWORK, PERMISSION, NOT_LOCAL }

sealed interface SessionState {
    /** Host: game announced, nobody there yet. Guest: connecting, waiting for the host's answer. */
    data object Waiting : SessionState

    /** Host only: someone wants to join. */
    data class JoinRequest(val peer: Peer) : SessionState

    /** Connected; a game is being prepared (clock sync, words) or the host is choosing a new one. */
    data object Preparing : SessionState

    /** Times in [view] are in this device's [DuelSession.clock]. */
    data class Playing(val view: DuelView) : SessionState

    /** [peerGone]: the other side left after the game; the result (and saving the words) stays (audit M9). */
    data class Over(val result: DuelResult, val peerGone: Boolean = false) : SessionState

    data class Ended(val reason: EndReason) : SessionState
}

/** One side of a duel, as the UI sees it. Host and guest render the same views. */
interface DuelSession {
    val isHost: Boolean
    val state: StateFlow<SessionState>
    val peer: StateFlow<Peer?>

    /** Set while the connection is lost: [clock] time until which the other side may come back. */
    val reconnectUntil: StateFlow<Long?>

    /** The words of the current game (the guest can save them afterwards). */
    val game: StateFlow<DuelGame?>
    val clock: MonoClock

    /** [reactionMs]: measured on this device from showing the question to answering. */
    fun answer(questionId: Int, text: String, reactionMs: Long)

    fun flip(card: Int)

    fun leave()
}
