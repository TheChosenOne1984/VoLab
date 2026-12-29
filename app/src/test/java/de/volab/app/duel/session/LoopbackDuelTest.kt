package de.volab.app.duel.session

import de.volab.app.domain.game.Sticker
import de.volab.app.duel.game.DuelAnswerType
import de.volab.app.duel.game.DuelModeKind
import de.volab.app.duel.game.DuelOptions
import de.volab.app.duel.game.DuelPhase
import de.volab.app.duel.game.DuelResult
import de.volab.app.duel.game.DuelView
import de.volab.app.duel.game.DuelVocab
import de.volab.app.duel.game.GUEST
import de.volab.app.duel.game.HOST
import de.volab.app.duel.game.QuestionView
import de.volab.app.duel.net.DuelDiscovery
import de.volab.app.duel.net.DuelHost
import de.volab.app.duel.net.DuelTiming
import de.volab.app.duel.net.MonoClock
import de.volab.app.duel.protocol.DuelMessage
import de.volab.app.duel.protocol.ErrorMsg
import de.volab.app.duel.protocol.FrameCodec
import de.volab.app.duel.protocol.GameOver
import de.volab.app.duel.protocol.GameSetup
import de.volab.app.duel.protocol.Hello
import de.volab.app.duel.protocol.JoinAccepted
import de.volab.app.duel.protocol.JoinRejected
import de.volab.app.duel.protocol.JoinRequest
import de.volab.app.duel.protocol.Protocol
import de.volab.app.duel.protocol.Ready
import de.volab.app.duel.protocol.RejectReason
import de.volab.app.duel.protocol.ViewUpdate
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Host and guest talk over real TCP sockets on the loopback interface (never another network): handshake, join
 * confirmation, clock sync, a whole game, disconnect + reconnect, and the error paths.
 */
class LoopbackDuelTest {
    private val timing =
        DuelTiming(heartbeatMs = 150, timeoutMs = 600, reconnectGraceMs = 4_000, reconnectRetryMs = 150, handshakeMs = 2_000)
    private val clock = MonoClock.Jvm
    private val hostScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val guestScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val vocab = listOf(
        DuelVocab("Hund", "dog"),
        DuelVocab("Katze", "cat"),
        DuelVocab("Haus", "house"),
        DuelVocab("Baum", "tree"),
    )

    private class FakeDiscovery : DuelDiscovery {
        val hosts = MutableStateFlow<List<DuelHost>>(emptyList())

        /** If set, the announcement is visible but "registering" takes until this completes (like NsdManager). */
        var registering: CompletableDeferred<Unit>? = null

        override suspend fun advertise(port: Int, deviceName: String, extra: Map<String, String>): Closeable {
            hosts.value =
                listOf(
                    DuelHost(
                        "k",
                        deviceName,
                        Protocol.VERSION,
                        InetAddress.getLoopbackAddress(),
                        port,
                        extra["kind"] ?: DuelHost.KIND_DUEL,
                        extra["title"].orEmpty(),
                        extra["n"]?.toIntOrNull() ?: 0,
                    ),
                )
            registering?.await()
            return Closeable { hosts.value = emptyList() }
        }

        override fun browse(): Flow<List<DuelHost>> = hosts
    }

    private val discovery = FakeDiscovery()

    @After
    fun tearDown() {
        hostScope.cancel()
        guestScope.cancel()
    }

    private fun host(options: DuelOptions) =
        DuelHostSession(hostScope, Peer("Tablet", 7, Sticker.STARS_25), "1.0", discovery, clock, timing, Random(5)).also {
            it.start(DuelGame(options, vocab, "de", "en"))
        }

    private fun guest() = DuelGuestSession(guestScope, Peer("Phone", 9), "1.0", clock, timing = timing)

    private suspend fun <T> StateFlow<T>.await(ms: Long = 10_000, predicate: (T) -> Boolean): T = withTimeout(ms) { first(predicate) }

    private suspend fun advertised(): DuelHost = discovery.hosts.await { it.isNotEmpty() }.first()

    private suspend fun connected(options: DuelOptions): Pair<DuelHostSession, DuelGuestSession> {
        val h = host(options)
        val g = guest()
        g.join(advertised())
        val request = h.state.await { it is SessionState.JoinRequest } as SessionState.JoinRequest
        assertEquals(Peer("Phone", 9), request.peer)
        h.accept()
        return h to g
    }

    private fun answerOf(q: QuestionView): String = vocab.first { it.source == q.prompt }.target

    /** Waits until [s] shows a question that has started (in its own clock), then answers it right. */
    private suspend fun answerRight(s: DuelSession): QuestionView {
        val q = (s.state.await { (it as? SessionState.Playing)?.view?.question != null } as SessionState.Playing).view.question!!
        val wait = q.startAt - s.clock.now()
        if (wait > 0) delay(wait + 20)
        s.answer(q.id, answerOf(q), 300)
        return q
    }

    private fun playing(s: DuelSession): DuelView? = (s.state.value as? SessionState.Playing)?.view

    @Test
    fun leavingWhileTheAnnouncementStarts_takesItBack() = runBlocking<Unit> {
        val gate = CompletableDeferred<Unit>()
        discovery.registering = gate
        val h = host(DuelOptions(mode = DuelModeKind.QUICK, rounds = 1))
        advertised()
        h.leave()
        h.state.await { it is SessionState.Ended }
        gate.complete(Unit)
        discovery.hosts.await { it.isEmpty() }
    }

    @Test
    fun aSecondGameAfterTheFirst_isFoundAndJoined() = runBlocking<Unit> {
        val (h1, g1) = connected(DuelOptions(mode = DuelModeKind.QUICK, rounds = 1))
        answerRight(g1)
        h1.state.await { it is SessionState.Over }
        g1.leave()
        h1.leave()
        h1.state.await { it is SessionState.Ended }
        val (_, g2) = connected(DuelOptions(mode = DuelModeKind.QUICK, rounds = 1))
        assertEquals(Peer("Tablet", 7, Sticker.STARS_25), g2.peer.await { it?.avatarId == 7 })
    }

    @Test
    fun wholeQuickDuelOverLoopback() = runBlocking<Unit> {
        val (h, g) = connected(DuelOptions(mode = DuelModeKind.QUICK, rounds = 1, answerType = DuelAnswerType.CHOICE))
        assertEquals(Peer("Tablet", 7, Sticker.STARS_25), g.peer.await { it?.avatarId == 7 })
        // Announcement stops once the guest is accepted.
        discovery.hosts.await { it.isEmpty() }
        assertEquals(vocab, g.game.await { it != null }!!.vocab)
        val q = answerRight(g)
        assertNotNull(q.choices)
        val over = g.state.await { it is SessionState.Over } as SessionState.Over
        assertEquals(GUEST, over.result.winner)
        assertEquals(GUEST, (h.state.await { it is SessionState.Over } as SessionState.Over).result.winner)
    }

    @Test
    fun rematchStartsANewGameOnTheSameConnection() = runBlocking<Unit> {
        val (h, g) = connected(DuelOptions(mode = DuelModeKind.QUICK, rounds = 1))
        answerRight(h)
        g.state.await { it is SessionState.Over }
        h.rematch()
        g.state.await { it is SessionState.Preparing || it is SessionState.Playing }
        answerRight(g)
        val over = h.state.await { it is SessionState.Over } as SessionState.Over
        assertEquals(GUEST, over.result.winner)
    }

    @Test
    fun guestTimesAreInTheGuestClock() = runBlocking<Unit> {
        val (_, g) = connected(DuelOptions(mode = DuelModeKind.TUG))
        val view = (g.state.await { it is SessionState.Playing } as SessionState.Playing).view
        // Same machine, same clock: the countdown ends a few seconds from now in the guest's clock.
        val left = view.question!!.startAt - clock.now()
        assertTrue("$left", left in 0..3_500)
    }

    @Test
    fun disconnectPausesAndReconnectResumes() = runBlocking<Unit> {
        val (h, g) = connected(DuelOptions(mode = DuelModeKind.TUG, ropeSteps = 5, timeLimitSeconds = 120))
        answerRight(g)
        h.state.await { playing(h)?.rope == 1 }
        g.dropConnectionForTest()
        assertNotNull(h.reconnectUntil.await { it != null })
        // Back again without any discovery.
        h.reconnectUntil.await { it == null }
        g.reconnectUntil.await { it == null }
        assertTrue(h.state.value is SessionState.Playing)
        // The game goes on where it was.
        delay(1_000)
        answerRight(g)
        h.state.await { playing(h)?.rope == 2 }
        g.state.await { playing(g)?.rope == 2 }
    }

    @Test
    fun guestThatDoesNotComeBackEndsTheGame() = runBlocking<Unit> {
        val (h, _) = connected(DuelOptions(mode = DuelModeKind.TUG))
        h.state.await { it is SessionState.Playing }
        guestScope.cancel() // gone without goodbye
        h.reconnectUntil.await { it != null }
        assertEquals(SessionState.Ended(EndReason.LOST), h.state.await(8_000) { it is SessionState.Ended })
    }

    @Test
    fun leavingEndsForBoth() = runBlocking<Unit> {
        val (h, g) = connected(DuelOptions(mode = DuelModeKind.RACE))
        g.state.await { it is SessionState.Playing }
        g.leave()
        assertEquals(SessionState.Ended(EndReason.PEER_LEFT), h.state.await { it is SessionState.Ended })
        assertEquals(SessionState.Ended(EndReason.SELF_LEFT), g.state.await { it is SessionState.Ended })
        assertNull(h.reconnectUntil.value)
    }

    @Test
    fun declinedGuestIsToldAndHostKeepsWaiting() = runBlocking<Unit> {
        val h = host(DuelOptions())
        val g = guest()
        g.join(advertised())
        h.state.await { it is SessionState.JoinRequest }
        h.decline()
        assertEquals(SessionState.Ended(EndReason.DECLINED), g.state.await { it is SessionState.Ended })
        assertEquals(SessionState.Waiting, h.state.await { it == SessionState.Waiting })
        // A second guest can still ask.
        guest().join(advertised())
        h.state.await { it is SessionState.JoinRequest }
    }

    @Test
    fun secondGuestIsBusy() = runBlocking<Unit> {
        val h = host(DuelOptions())
        val target = advertised()
        guest().join(target)
        h.state.await { it is SessionState.JoinRequest }
        val second = guest()
        second.join(target)
        assertEquals(SessionState.Ended(EndReason.BUSY), second.state.await { it is SessionState.Ended })
    }

    @Test
    fun otherProtocolVersionIsRejected() = runBlocking<Unit> {
        host(DuelOptions())
        val target = advertised()
        Socket(target.address, target.port).use { s ->
            val out = DataOutputStream(s.getOutputStream())
            val input = DataInputStream(BufferedInputStream(s.getInputStream()))
            FrameCodec.write(out, Hello(Protocol.VERSION + 1, "9.0", "Future", 1))
            // The host may reject right after the Hello and close: the second write can then hit a closed socket.
            runCatching { FrameCodec.write(out, JoinRequest()) }
            val replies = generateSequence { runCatching { FrameCodec.read(input) }.getOrNull() }.take(3).toList()
            assertTrue(replies.toString(), replies.contains(JoinRejected(RejectReason.VERSION)))
        }
    }

    /** A hand-written host, to send things in the wrong order or invalid data. */
    private fun rawHost(script: suspend (read: () -> DuelMessage, send: (DuelMessage) -> Unit) -> Unit): DuelHost {
        val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        hostScope.launch(Dispatchers.IO) {
            try {
                server.accept().use { s ->
                    val out = DataOutputStream(s.getOutputStream())
                    val input = DataInputStream(BufferedInputStream(s.getInputStream()))
                    script({ FrameCodec.read(input) }, { FrameCodec.write(out, it) })
                    delay(5_000)
                }
            } finally {
                server.close()
            }
        }
        return DuelHost("raw", "Raw", Protocol.VERSION, InetAddress.getLoopbackAddress(), server.localPort)
    }

    @Test
    fun outOfOrderMessagesAreIgnored() = runBlocking<Unit> {
        val setup = GameSetup(2, DuelOptions(mode = DuelModeKind.QUICK), vocab, "de", "en")
        val readyGot = MutableStateFlow(false)
        val target = rawHost { read, send ->
            assertTrue(read() is Hello)
            assertTrue(read() is JoinRequest)
            send(Hello(Protocol.VERSION, "1.0", "Raw", 1))
            send(JoinAccepted("t"))
            // A view before any setup, and one of another game: both dropped.
            send(ViewUpdate(2, DuelView(DuelModeKind.QUICK, GUEST)))
            send(setup)
            var m = read()
            while (m !is Ready) m = read()
            assertEquals(Ready(2), m)
            readyGot.value = true
            send(ViewUpdate(1, DuelView(DuelModeKind.QUICK, GUEST, phase = DuelPhase.FINISHED)))
            send(ViewUpdate(2, DuelView(DuelModeKind.QUICK, GUEST, scores = listOf(4, 2))))
        }
        val g = guest()
        g.join(target)
        g.state.await { it == SessionState.Preparing }
        readyGot.await { it }
        val view = (g.state.await { it is SessionState.Playing } as SessionState.Playing).view
        assertEquals(listOf(4, 2), view.scores)
        assertEquals(HOST, view.scores.indexOf(4))
    }

    @Test
    fun invalidSetupEndsTheGameAndIsReported() = runBlocking<Unit> {
        val reported = MutableStateFlow<DuelMessage?>(null)
        val target = rawHost { read, send ->
            read()
            read()
            send(JoinAccepted("t"))
            send(GameSetup(1, DuelOptions(), List(Protocol.MAX_VOCAB + 1) { DuelVocab("a$it", "b$it") }, "de", "en"))
            var m = read()
            while (m !is ErrorMsg) m = read()
            reported.value = m
        }
        val g = guest()
        g.join(target)
        assertEquals(SessionState.Ended(EndReason.PROTOCOL), g.state.await { it is SessionState.Ended })
        assertEquals(ErrorMsg("setup"), reported.await { it != null })
        assertNull(g.game.value)
    }

    // --- Audit fixes (M1, M2, M9, M10) ---------------------------------------------------------

    @Test
    fun aResultWithoutPlayers_endsCleanlyInsteadOfCrashing() = runBlocking<Unit> {
        val target = rawHost { read, send ->
            read()
            read()
            send(JoinAccepted("t"))
            send(GameSetup(3, DuelOptions(mode = DuelModeKind.QUICK), vocab, "de", "en"))
            var m = read()
            while (m !is Ready) m = read()
            send(GameOver(3, DuelResult(DuelModeKind.QUICK, winner = null, players = emptyList())))
        }
        val g = guest()
        g.join(target)
        assertEquals(SessionState.Ended(EndReason.PROTOCOL), g.state.await { it is SessionState.Ended })
    }

    @Test
    fun theResultStays_whenTheOtherSideLeavesAfterTheGame() = runBlocking<Unit> {
        val (h, g) = connected(DuelOptions(mode = DuelModeKind.QUICK, rounds = 1))
        answerRight(g)
        g.state.await { it is SessionState.Over }
        h.leave()
        val over = g.state.await { (it as? SessionState.Over)?.peerGone == true } as SessionState.Over
        assertEquals(GUEST, over.result.winner)
    }

    @Test
    fun guestCancelsTheRequest_hostIsFreeAgain() = runBlocking<Unit> {
        val h = host(DuelOptions(mode = DuelModeKind.QUICK, rounds = 1))
        val g = guest()
        g.join(advertised())
        h.state.await { it is SessionState.JoinRequest }
        g.leave()
        h.state.await { it == SessionState.Waiting }
    }

    @Test
    fun hostLeavesDuringTheRequest_guestIsTold() = runBlocking<Unit> {
        val h = host(DuelOptions(mode = DuelModeKind.QUICK, rounds = 1))
        val g = guest()
        g.join(advertised())
        h.state.await { it is SessionState.JoinRequest }
        h.leave()
        assertEquals(SessionState.Ended(EndReason.PEER_LEFT), g.state.await { it is SessionState.Ended })
    }

    @Test
    fun aHugeFrameBeforeAcceptance_isTurnedAway() = runBlocking<Unit> {
        val h = host(DuelOptions(mode = DuelModeKind.QUICK, rounds = 1))
        val target = advertised()
        val closed = kotlinx.coroutines.withContext(Dispatchers.IO) {
            Socket(target.address, target.port).use { s ->
                s.soTimeout = 5_000
                val out = DataOutputStream(s.getOutputStream())
                out.writeInt(Protocol.MAX_PEER_FRAME_BYTES + 1)
                out.flush()
                val input = DataInputStream(BufferedInputStream(s.getInputStream()))
                runCatching { FrameCodec.read(input) } // the host's hello
                runCatching { while (true) FrameCodec.read(input) }.isFailure
            }
        }
        assertTrue(closed)
        assertEquals(SessionState.Waiting, h.state.value)
    }
}
