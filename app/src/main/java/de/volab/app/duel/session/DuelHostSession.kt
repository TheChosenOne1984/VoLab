package de.volab.app.duel.session

import de.volab.app.domain.game.Sticker
import de.volab.app.duel.game.DuelContext
import de.volab.app.duel.game.DuelMode
import de.volab.app.duel.game.DuelView
import de.volab.app.duel.game.GUEST
import de.volab.app.duel.game.HOST
import de.volab.app.duel.game.PlayerAction
import de.volab.app.duel.game.mapTimes
import de.volab.app.duel.net.ClockSync
import de.volab.app.duel.net.ConnectionEnd
import de.volab.app.duel.net.DiscoveryError
import de.volab.app.duel.net.DiscoveryException
import de.volab.app.duel.net.DuelConnection
import de.volab.app.duel.net.DuelDiscovery
import de.volab.app.duel.net.DuelServer
import de.volab.app.duel.net.DuelTiming
import de.volab.app.duel.net.MonoClock
import de.volab.app.duel.protocol.AnswerMsg
import de.volab.app.duel.protocol.ClockPing
import de.volab.app.duel.protocol.ClockPong
import de.volab.app.duel.protocol.DuelMessage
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
import java.io.Closeable
import java.io.IOException
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The host side: announces the game, asks its user before anyone joins (one guest per game), then runs the game as
 * the only authority. The guest only gets views and sends answers.
 *
 * Time: the mode runs on a game clock (this device's monotonic clock minus pauses). While the guest reconnects the game
 * clock stands still, so no question runs out meanwhile. Times sent to the guest are converted into its clock with the
 * offset from [ClockSync].
 *
 * All state is confined to one thread ([scope] runs on a single-threaded dispatcher).
 */
class DuelHostSession(
    parent: CoroutineScope,
    private val me: Peer,
    private val appVersion: String,
    private val discovery: DuelDiscovery,
    override val clock: MonoClock,
    private val timing: DuelTiming = DuelTiming(),
    private val random: Random = Random.Default,
    private val ignoreArticles: Boolean = true,
) : DuelSession {
    override val isHost = true
    override val state = MutableStateFlow<SessionState>(SessionState.Waiting)
    override val peer = MutableStateFlow<Peer?>(null)
    override val reconnectUntil = MutableStateFlow<Long?>(null)
    override val game = MutableStateFlow<DuelGame?>(null)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(
        parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]) + Dispatchers.IO.limitedParallelism(1),
    )

    private enum class Phase { NONE, SETUP, PLAYING, OVER }

    private var phase = Phase.NONE
    private var server: DuelServer? = null
    private var listenPort = 0
    private var advert: Closeable? = null
    private var conn: DuelConnection? = null
    private var pendingDecision: CompletableDeferred<Boolean>? = null
    private var token = ""
    private var gameId = 0
    private var mode: DuelMode? = null
    private var offset = 0L
    private var pausedTotal = 0L
    private var pausedAt: Long? = null
    private var lastGuestView: DuelView? = null
    private var gameJob: Job? = null
    private var ended = false
    private val inbox = Channel<DuelMessage>(Channel.UNLIMITED)
    private val pongs = Channel<ClockPong>(Channel.UNLIMITED)
    private val actions = Channel<PlayerAction>(Channel.UNLIMITED)

    init {
        scope.coroutineContext.job.invokeOnCompletion { closeSockets() }
    }

    /** The port the game listens on (for tests and the reconnect). */
    val port: Int get() = listenPort

    /** Announces [first] and waits for a guest. */
    fun start(first: DuelGame) {
        game.value = first
        scope.launch {
            try {
                listen(0)
                val handle = discovery.advertise(listenPort, me.deviceName)
                // Left (or a guest came) while the announcement was starting: take it back at once, or it stays.
                if (ended || server == null) runCatching { handle.close() } else advert = handle
            } catch (e: DiscoveryException) {
                finish(if (e.error == DiscoveryError.PERMISSION) EndReason.PERMISSION else EndReason.NETWORK)
            } catch (e: IOException) {
                finish(EndReason.NETWORK)
            }
        }
    }

    /** Opens the server socket and accepts connections until it is closed again. */
    private fun listen(port: Int) {
        val s = DuelServer(port)
        server = s
        listenPort = s.port
        scope.launch {
            while (true) {
                val socket = try {
                    s.accept()
                } catch (e: IOException) {
                    return@launch
                }
                scope.launch { handshake(DuelConnection(socket, scope, timing, Protocol.MAX_PEER_FRAME_BYTES)) }
            }
        }
    }

    private fun stopListening() {
        runCatching { advert?.close() }
        advert = null
        server?.close()
        server = null
    }

    private suspend fun handshake(c: DuelConnection) {
        c.send(Hello(Protocol.VERSION, appVersion, me.deviceName, me.avatarId, me.badge?.name))
        val hello = withTimeoutOrNull(timing.handshakeMs) { c.incoming.receiveCatching().getOrNull() } as? Hello
        if (hello == null) return c.close(ConnectionEnd.PROTOCOL)
        if (hello.proto != Protocol.VERSION) {
            c.send(JoinRejected(RejectReason.VERSION))
            return c.close(ConnectionEnd.LEFT)
        }
        val join = withTimeoutOrNull(timing.handshakeMs) { c.incoming.receiveCatching().getOrNull() } as? JoinRequest
            ?: return c.close(ConnectionEnd.PROTOCOL)
        if (ended) return c.close(ConnectionEnd.LEFT)
        val who = Peer(SetupValidator.deviceName(hello.deviceName), hello.avatarId, Sticker.fromName(hello.badge))
        if (join.resumeToken != null) {
            if (join.resumeToken == token && reconnectUntil.value != null && who.deviceName == peer.value?.deviceName) {
                resume(c)
            } else {
                c.send(JoinRejected(RejectReason.BUSY))
                c.close(ConnectionEnd.LEFT)
            }
            return
        }
        if (conn != null || pendingDecision != null || phase != Phase.NONE) {
            c.send(JoinRejected(RejectReason.BUSY))
            return c.close(ConnectionEnd.LEFT)
        }
        val decision = CompletableDeferred<Boolean>()
        pendingDecision = decision
        state.value = SessionState.JoinRequest(who)
        val accepted: Boolean? = try {
            select<Boolean?> {
                decision.onAwait { it }
                c.ended.onAwait { null }
            }
        } catch (e: CancellationException) {
            // The host left while the request was open: tell the guest instead of leaving it waiting (audit M10).
            withContext(NonCancellable) { withTimeoutOrNull(DuelConnection.LEAVE_TIMEOUT_MS) { c.leave() } ?: c.close(ConnectionEnd.LEFT) }
            throw e
        }
        pendingDecision = null
        when (accepted) {
            null -> if (!ended) state.value = SessionState.Waiting
            false -> {
                c.send(JoinRejected(RejectReason.DECLINED))
                c.close(ConnectionEnd.LEFT)
                if (!ended) state.value = SessionState.Waiting
            }
            true -> {
                // One guest per game: stop announcing and listening right away.
                stopListening()
                token = UUID.randomUUID().toString()
                peer.value = who
                attach(c)
                c.send(JoinAccepted(token))
                startGame()
            }
        }
    }

    fun accept() {
        scope.launch { pendingDecision?.complete(true) }
    }

    fun decline() {
        scope.launch { pendingDecision?.complete(false) }
    }

    /** Uses [c] for the game: its messages go to [inbox], its end to [onConnectionEnd]. */
    private fun attach(c: DuelConnection) {
        conn = c
        scope.launch {
            for (m in c.incoming) if (m is ClockPong) pongs.trySend(m) else inbox.trySend(m)
        }
        scope.launch {
            val end = c.ended.await()
            if (conn === c) onConnectionEnd(end)
        }
    }

    private fun onConnectionEnd(end: ConnectionEnd) {
        conn = null
        if (ended) return
        when (end) {
            ConnectionEnd.LEFT -> finish(EndReason.PEER_LEFT)
            ConnectionEnd.PROTOCOL -> finish(EndReason.PROTOCOL)
            ConnectionEnd.LOST -> {
                // Pause and wait for the guest on the same port; it comes back without discovery.
                pausedAt = clock.now()
                val until = clock.now() + timing.reconnectGraceMs
                reconnectUntil.value = until
                try {
                    listen(listenPort)
                } catch (e: IOException) {
                    return finish(EndReason.LOST)
                }
                scope.launch {
                    delay(timing.reconnectGraceMs)
                    if (reconnectUntil.value == until && conn == null) finish(EndReason.LOST)
                }
            }
        }
    }

    private suspend fun resume(c: DuelConnection) {
        server?.close()
        server = null
        pausedAt?.let { pausedTotal += clock.now() - it }
        pausedAt = null
        reconnectUntil.value = null
        attach(c)
        c.send(JoinAccepted(token))
        syncClock(c)
        lastGuestView = null
        when (phase) {
            Phase.SETUP -> sendSetup()
            Phase.OVER -> mode?.let { c.send(GameOver(gameId, it.result())) }
            else -> Unit // the game loop sends the current view
        }
    }

    private suspend fun syncClock(c: DuelConnection) {
        while (pongs.tryReceive().isSuccess) Unit
        val samples = (0 until ClockSync.SAMPLES).mapNotNull { seq ->
            val sent = clock.now()
            if (!c.send(ClockPing(seq, sent))) return@mapNotNull null
            withTimeoutOrNull(timing.handshakeMs) {
                var pong: ClockPong
                do pong = pongs.receive() while (pong.seq != seq || pong.hostTime != sent)
                ClockSync.Sample(sent, pong.guestTime, clock.now())
            }
        }
        if (samples.isNotEmpty()) offset = ClockSync.offset(samples)
    }

    /** Same words, new order: everything else stays. */
    fun rematch() {
        scope.launch { if (phase == Phase.OVER && conn != null) startGame() }
    }

    /** A different game with the same guest. */
    fun newGame(next: DuelGame) {
        scope.launch {
            if (phase != Phase.OVER || conn == null) return@launch
            game.value = next
            startGame()
        }
    }

    private suspend fun sendSetup() {
        val g = game.value ?: return
        conn?.send(GameSetup(gameId, g.options, g.vocab, g.sourceLocale, g.targetLocale))
    }

    private fun startGame() {
        gameJob?.cancel()
        gameJob = scope.launch {
            gameId++
            phase = Phase.SETUP
            mode = null
            state.value = SessionState.Preparing
            conn?.let { syncClock(it) }
            sendSetup()
            // Wait for the guest; answers of an older game are dropped.
            while (true) {
                val m = inbox.receive()
                if (m is Ready && m.gameId == gameId) break
            }
            runGame()
        }
    }

    private fun gameNow(): Long = clock.now() - pausedTotal - (pausedAt?.let { clock.now() - it } ?: 0)

    private fun toHostClock(t: Long): Long = t + pausedTotal

    private fun toGuestClock(t: Long): Long = t + pausedTotal + offset

    private suspend fun runGame() {
        val g = game.value ?: return
        val m = DuelMode.create(g.options.mode)
        m.setup(DuelContext(g.vocab, g.options, g.sourceLocale, g.targetLocale, random, ignoreArticles), gameNow())
        mode = m
        phase = Phase.PLAYING
        lastGuestView = null
        while (true) actions.tryReceive().getOrNull() ?: break
        while (true) {
            val paused = pausedAt != null
            val now = gameNow()
            if (!paused) {
                while (true) {
                    when (val msg = inbox.tryReceive().getOrNull() ?: break) {
                        is AnswerMsg -> if (msg.gameId == gameId) {
                            m.onAnswer(GUEST, PlayerAction.Answer(msg.questionId, msg.answer.take(Protocol.MAX_TEXT), msg.reactionMs), now)
                        }
                        is FlipMsg -> if (msg.gameId == gameId) m.onAnswer(GUEST, PlayerAction.Flip(msg.card), now)
                        else -> Unit
                    }
                }
                while (true) m.onAnswer(HOST, actions.tryReceive().getOrNull() ?: break, now)
                m.onTick(now)
            }
            if (m.isFinished()) {
                val result = m.result()
                phase = Phase.OVER
                conn?.send(GameOver(gameId, result))
                state.value = SessionState.Over(result)
                return
            }
            state.value = SessionState.Playing(m.view(HOST, now).mapTimes(::toHostClock))
            val guestView = m.view(GUEST, now)
            val c = conn
            if (!paused && c != null && guestView != lastGuestView) {
                if (c.send(ViewUpdate(gameId, guestView.mapTimes(::toGuestClock)))) lastGuestView = guestView
            }
            delay(timing.tickMs)
        }
    }

    override fun answer(questionId: Int, text: String, reactionMs: Long) {
        scope.launch { if (pausedAt == null) actions.trySend(PlayerAction.Answer(questionId, text, reactionMs)) }
    }

    override fun flip(card: Int) {
        scope.launch { if (pausedAt == null) actions.trySend(PlayerAction.Flip(card)) }
    }

    override fun leave() {
        scope.launch {
            ended = true
            conn?.leave()
            finish(EndReason.SELF_LEFT)
        }
    }

    private fun finish(reason: EndReason) {
        ended = true
        gameJob?.cancel()
        pendingDecision?.cancel()
        reconnectUntil.value = null
        val over = state.value as? SessionState.Over
        state.value = if (over != null && reason != EndReason.SELF_LEFT) over.copy(peerGone = true) else SessionState.Ended(reason)
        closeSockets()
    }

    private fun closeSockets() {
        runCatching { advert?.close() }
        advert = null
        server?.close()
        server = null
        conn?.close(ConnectionEnd.LEFT)
        conn = null
    }

    /** Test hook. */
    internal fun dropConnectionForTest() = conn?.dropForTest()
}
