package de.volab.app.duel.session

import de.volab.app.domain.game.Sticker
import de.volab.app.duel.net.ConnectionEnd
import de.volab.app.duel.net.DuelConnection
import de.volab.app.duel.net.DuelConnector
import de.volab.app.duel.net.DuelHost
import de.volab.app.duel.net.DuelTiming
import de.volab.app.duel.net.MonoClock
import de.volab.app.duel.net.NotLocalException
import de.volab.app.duel.protocol.AnswerMsg
import de.volab.app.duel.protocol.ClockPing
import de.volab.app.duel.protocol.ClockPong
import de.volab.app.duel.protocol.DuelMessage
import de.volab.app.duel.protocol.ErrorMsg
import de.volab.app.duel.protocol.FlipMsg
import de.volab.app.duel.protocol.GameOver
import de.volab.app.duel.protocol.GameSetup
import de.volab.app.duel.protocol.Hello
import de.volab.app.duel.protocol.JoinAccepted
import de.volab.app.duel.protocol.JoinRejected
import de.volab.app.duel.protocol.JoinRequest
import de.volab.app.duel.protocol.Protocol
import de.volab.app.duel.protocol.Ready
import de.volab.app.duel.protocol.RejectReason
import de.volab.app.duel.protocol.SetupValidator
import de.volab.app.duel.protocol.ViewUpdate
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The guest side: connects to a host in the local network, waits for the host's OK, then shows what the host sends
 * and sends answers back. Setup, views and result are validated ([SetupValidator]); the words stay in memory only, unless
 * the user saves them after the game.
 */
class DuelGuestSession(
    parent: CoroutineScope,
    private val me: Peer,
    private val appVersion: String,
    override val clock: MonoClock,
    private val connector: DuelConnector = DuelConnector.Tcp,
    private val timing: DuelTiming = DuelTiming(),
) : DuelSession {
    override val isHost = false
    override val state = MutableStateFlow<SessionState>(SessionState.Waiting)
    override val peer = MutableStateFlow<Peer?>(null)
    override val reconnectUntil = MutableStateFlow<Long?>(null)
    override val game = MutableStateFlow<DuelGame?>(null)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(
        parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]) + Dispatchers.IO.limitedParallelism(1),
    )

    private var host: DuelHost? = null
    private var conn: DuelConnection? = null

    /** The connection while the join request is open (before [attach]); leaving must close it too (audit M10). */
    private var pending: DuelConnection? = null
    private var token: String? = null
    private var gameId = -1
    private var ended = false
    private val retry = Channel<Unit>(Channel.CONFLATED)

    init {
        scope.coroutineContext.job.invokeOnCompletion { conn?.close(ConnectionEnd.LEFT) }
    }

    fun join(target: DuelHost) {
        host = target
        peer.value = Peer(SetupValidator.deviceName(target.deviceName), 0)
        scope.launch {
            val c = try {
                open(target)
            } catch (e: NotLocalException) {
                return@launch finish(EndReason.NOT_LOCAL)
            } catch (e: IOException) {
                return@launch finish(EndReason.NETWORK)
            }
            pending = c
            val reply = handshake(c, null)
            pending = null
            if (ended) return@launch c.close(ConnectionEnd.LEFT)
            when (reply) {
                is JoinAccepted -> {
                    token = reply.resumeToken
                    state.value = SessionState.Preparing
                    attach(c)
                }
                is JoinRejected -> {
                    c.close(ConnectionEnd.LEFT)
                    finish(
                        when (reply.reason) {
                            RejectReason.VERSION -> EndReason.VERSION
                            RejectReason.DECLINED -> EndReason.DECLINED
                            RejectReason.BUSY -> EndReason.BUSY
                        },
                    )
                }
                else -> {
                    val versionMismatch = reply is Hello
                    // No reply: the connection ended. A goodbye from the host means it left, not that the network broke.
                    val hostLeft = reply == null && c.ended.await() == ConnectionEnd.LEFT
                    c.close(ConnectionEnd.LEFT)
                    if (!ended) {
                        finish(
                            when {
                                versionMismatch -> EndReason.VERSION
                                hostLeft -> EndReason.PEER_LEFT
                                else -> EndReason.LOST
                            },
                        )
                    }
                }
            }
        }
    }

    private suspend fun open(target: DuelHost): DuelConnection =
        DuelConnection(connector.connect(target.address, target.port, timing.connectTimeoutMs), scope, timing)

    /**
     * Hello + JoinRequest, then waits for the host's decision. Returns [JoinAccepted], [JoinRejected], the host's
     * [Hello] when its protocol differs, or null when the connection ended.
     */
    private suspend fun handshake(c: DuelConnection, resumeToken: String?): DuelMessage? {
        c.send(Hello(Protocol.VERSION, appVersion, me.deviceName, me.avatarId, me.badge?.name))
        c.send(JoinRequest(resumeToken))
        for (m in c.incoming) {
            when (m) {
                is Hello -> {
                    if (m.proto != Protocol.VERSION) return m
                    peer.value = Peer(SetupValidator.deviceName(m.deviceName), m.avatarId, Sticker.fromName(m.badge))
                }
                is JoinAccepted, is JoinRejected -> return m
                else -> Unit
            }
        }
        return null
    }

    private fun attach(c: DuelConnection) {
        conn = c
        scope.launch { for (m in c.incoming) handle(c, m) }
        scope.launch {
            val end = c.ended.await()
            if (conn === c) onConnectionEnd(end)
        }
    }

    private suspend fun handle(c: DuelConnection, m: DuelMessage) {
        when (m) {
            is ClockPing -> c.send(ClockPong(m.seq, m.hostTime, clock.now()))
            is GameSetup -> {
                val valid = SetupValidator.validate(m)
                if (valid == null) {
                    c.send(ErrorMsg("setup"))
                    c.leave()
                    return finish(EndReason.PROTOCOL)
                }
                gameId = valid.gameId
                game.value = DuelGame(valid.options, valid.vocab, valid.sourceLocale, valid.targetLocale)
                state.value = SessionState.Preparing
                c.send(Ready(gameId))
            }
            // Views and results of another (older) game, or before the setup, are dropped.
            is ViewUpdate -> if (m.gameId == gameId && state.value !is SessionState.Over) {
                val view = SetupValidator.validView(m.view) ?: return protocolError(c)
                state.value = SessionState.Playing(view)
            }
            is GameOver -> if (m.gameId == gameId) {
                val result = SetupValidator.validResult(m.result, game.value?.vocab?.size ?: 0) ?: return protocolError(c)
                state.value = SessionState.Over(result)
            }
            is ErrorMsg -> finish(EndReason.PROTOCOL)
            else -> Unit
        }
    }

    /** The host sent something that cannot be shown: end cleanly instead of crashing (audit M1). */
    private suspend fun protocolError(c: DuelConnection) {
        c.send(ErrorMsg("data"))
        c.leave()
        finish(EndReason.PROTOCOL)
    }

    private fun onConnectionEnd(end: ConnectionEnd) {
        conn = null
        if (ended) return
        when (end) {
            ConnectionEnd.LEFT -> finish(EndReason.PEER_LEFT)
            ConnectionEnd.PROTOCOL -> finish(EndReason.PROTOCOL)
            ConnectionEnd.LOST -> scope.launch { reconnect() }
        }
    }

    /** Tries to get back to the same host (no discovery needed) until the grace period ends. */
    private suspend fun reconnect() {
        val target = host ?: return finish(EndReason.LOST)
        val until = clock.now() + timing.reconnectGraceMs
        reconnectUntil.value = until
        while (!ended && clock.now() < until) {
            withTimeoutOrNull(timing.reconnectRetryMs) { retry.receive() }
            val c = try {
                open(target)
            } catch (e: IOException) {
                continue
            }
            when (handshake(c, token)) {
                is JoinAccepted -> {
                    reconnectUntil.value = null
                    attach(c)
                    return
                }
                is JoinRejected -> {
                    c.close(ConnectionEnd.LEFT)
                    break
                }
                else -> c.close(ConnectionEnd.LEFT)
            }
        }
        if (!ended) finish(EndReason.LOST)
    }

    /** "Erneut verbinden": try now instead of waiting for the next attempt. */
    fun retryNow() {
        retry.trySend(Unit)
    }

    override fun answer(questionId: Int, text: String, reactionMs: Long) {
        scope.launch { conn?.send(AnswerMsg(gameId, questionId, text.take(Protocol.MAX_TEXT), reactionMs)) }
    }

    override fun flip(card: Int) {
        scope.launch { conn?.send(FlipMsg(gameId, card)) }
    }

    override fun leave() {
        scope.launch {
            ended = true
            pending?.leave()
            conn?.leave()
            finish(EndReason.SELF_LEFT)
        }
    }

    private fun finish(reason: EndReason) {
        ended = true
        reconnectUntil.value = null
        val over = state.value as? SessionState.Over
        state.value = if (over != null && reason != EndReason.SELF_LEFT) over.copy(peerGone = true) else SessionState.Ended(reason)
        conn?.close(ConnectionEnd.LEFT)
        conn = null
    }

    /** Test hook. */
    internal fun dropConnectionForTest() = conn?.dropForTest()
}
