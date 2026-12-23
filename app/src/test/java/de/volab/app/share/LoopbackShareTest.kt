package de.volab.app.share

import de.volab.app.duel.net.DuelDiscovery
import de.volab.app.duel.net.DuelHost
import de.volab.app.duel.net.DuelTiming
import de.volab.app.duel.protocol.FrameCodec
import de.volab.app.duel.protocol.Hello
import de.volab.app.duel.protocol.JoinRejected
import de.volab.app.duel.protocol.Protocol
import de.volab.app.duel.protocol.RejectReason
import de.volab.app.duel.protocol.ShareAsk
import de.volab.app.duel.session.Peer
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.Socket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A teacher's device sends words to several receivers over loopback sockets. */
class LoopbackShareTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val timing = DuelTiming(heartbeatMs = 150, timeoutMs = 600, handshakeMs = 2_000)
    private val pkg =
        SharePackage(
            src = "de",
            tgt = "en",
            lang = "Englisch",
            lists = listOf(ShareList("Unit 4", listOf(ShareWord("Hund", "dog"), ShareWord("Katze", "cat")))),
        )
    private val hosts = MutableStateFlow<List<DuelHost>>(emptyList())
    private val discovery = object : DuelDiscovery {
        override suspend fun advertise(port: Int, deviceName: String, extra: Map<String, String>): Closeable {
            hosts.value = listOf(
                DuelHost(
                    "s",
                    deviceName,
                    Protocol.VERSION,
                    InetAddress.getLoopbackAddress(),
                    port,
                    extra.getValue("kind"),
                    extra.getValue("title"),
                    extra.getValue("n").toInt(),
                ),
            )
            return Closeable { hosts.value = emptyList() }
        }

        override fun browse() = hosts
    }

    @After
    fun tearDown() = scope.cancel()

    private suspend fun <T> StateFlow<T>.await(predicate: (T) -> Boolean): T = withTimeout(10_000) { first(predicate) }

    private fun receiver(name: String) = ShareReceiver(scope, Peer(name, 1), "1.0", timing = timing)

    @Test
    fun teacherSendsToAllWaitingDevices() = runBlocking<Unit> {
        val sender = ShareSender(scope, Peer("Lehrer-Tablet", 4), "1.0", discovery, pkg, timing)
        sender.start()
        val host = hosts.await { it.isNotEmpty() }.first()
        assertEquals(DuelHost.KIND_SHARE, host.kind)
        assertEquals("Unit 4", host.title)
        assertEquals(2, host.words)
        val a = receiver("Tablet A").also { it.join(host) }
        val b = receiver("Tablet B").also { it.join(host) }
        sender.receivers.await { it.size == 2 }
        // Nothing arrives before the sender decides.
        assertEquals(ShareReceiver.State.Waiting, a.state.value)
        sender.sendAll()
        assertEquals(ShareReceiver.State.Received(pkg), a.state.await { it is ShareReceiver.State.Received })
        assertEquals(ShareReceiver.State.Received(pkg), b.state.await { it is ShareReceiver.State.Received })
        assertEquals(Peer("Lehrer-Tablet", 4), a.sender.value)
        a.finish(saved = true)
        b.finish(saved = false)
        sender.receivers.await { list -> list.map { it.status }.toSet() == setOf(ShareSender.Status.SAVED, ShareSender.Status.GONE) }
    }

    @Test
    fun senderCanSendToOneAndLeftReceiversAreMarked() = runBlocking<Unit> {
        val sender = ShareSender(scope, Peer("Lehrer", 4), "1.0", discovery, pkg, timing)
        sender.start()
        val host = hosts.await { it.isNotEmpty() }.first()
        val a = receiver("A").also { it.join(host) }
        val b = receiver("B").also { it.join(host) }
        val list = sender.receivers.await { it.size == 2 }
        sender.send(list.first { it.peer.deviceName == "A" }.id)
        a.state.await { it is ShareReceiver.State.Received }
        assertEquals(ShareReceiver.State.Waiting, b.state.value)
        b.finish(saved = false) // leaves without words
        sender.receivers.await { l -> l.first { it.peer.deviceName == "B" }.status == ShareSender.Status.GONE }
        sender.stop()
        hosts.await { it.isEmpty() }
    }

    @Test
    fun receiverScreenClosedAfterReceiving_isNotLeftAsSent() = runBlocking<Unit> {
        val sender = ShareSender(scope, Peer("Lehrer", 4), "1.0", discovery, pkg, timing)
        sender.start()
        val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val a = ShareReceiver(receiverScope, Peer("A", 1), "1.0", timing = timing)
        a.join(hosts.await { it.isNotEmpty() }.first())
        sender.receivers.await { it.size == 1 }
        sender.sendAll()
        a.state.await { it is ShareReceiver.State.Received }
        sender.receivers.await { l -> l.single().status == ShareSender.Status.SENT }
        receiverScope.cancel() // the screen is closed without saving (audit L15)
        sender.receivers.await { l -> l.single().status == ShareSender.Status.GONE }
    }

    @Test
    fun senderLeavingIsReported() = runBlocking<Unit> {
        val sender = ShareSender(scope, Peer("Lehrer", 4), "1.0", discovery, pkg, timing)
        sender.start()
        val a = receiver("A").also { it.join(hosts.await { it.isNotEmpty() }.first()) }
        sender.receivers.await { it.size == 1 }
        sender.stop()
        assertEquals(ShareReceiver.State.Failed(ShareReceiver.Reason.LEFT), a.state.await { it is ShareReceiver.State.Failed })
    }

    @Test
    fun otherVersionIsRejected() = runBlocking<Unit> {
        ShareSender(scope, Peer("Lehrer", 4), "1.0", discovery, pkg, timing).start()
        val host = hosts.await { it.isNotEmpty() }.first()
        Socket(host.address, host.port).use { s ->
            val out = DataOutputStream(s.getOutputStream())
            val input = DataInputStream(BufferedInputStream(s.getInputStream()))
            FrameCodec.write(out, Hello(Protocol.VERSION + 1, "9", "Zukunft", 1))
            FrameCodec.write(out, ShareAsk)
            val replies = generateSequence { runCatching { FrameCodec.read(input) }.getOrNull() }.take(3).toList()
            assertTrue(replies.toString(), replies.contains(JoinRejected(RejectReason.VERSION)))
        }
    }
}
