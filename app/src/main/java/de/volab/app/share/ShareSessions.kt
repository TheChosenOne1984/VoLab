package de.volab.app.share

import de.volab.app.domain.game.Sticker
import de.volab.app.duel.net.ConnectionEnd
import de.volab.app.duel.net.DiscoveryError
import de.volab.app.duel.net.DiscoveryException
import de.volab.app.duel.net.DuelConnection
import de.volab.app.duel.net.DuelConnector
import de.volab.app.duel.net.DuelDiscovery
import de.volab.app.duel.net.DuelHost
import de.volab.app.duel.net.DuelServer
import de.volab.app.duel.net.DuelTiming
import de.volab.app.duel.net.NotLocalException
import de.volab.app.duel.protocol.Hello
import de.volab.app.duel.protocol.JoinRejected
import de.volab.app.duel.protocol.Protocol
import de.volab.app.duel.protocol.RejectReason
import de.volab.app.duel.protocol.SetupValidator
import de.volab.app.duel.protocol.ShareAsk
import de.volab.app.duel.protocol.ShareData
import de.volab.app.duel.protocol.ShareThanks
import de.volab.app.duel.session.Peer
import java.io.Closeable
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Wi-Fi sharing, sender side (e.g. a teacher): announces the words, every device that asks appears in [receivers],
 * the sender decides when to send (to one or all). Nothing is sent before that; only words and list names go out.
 */
class ShareSender(
    parent: CoroutineScope,
    private val me: Peer,
    private val appVersion: String,
    private val discovery: DuelDiscovery,
    private val pkg: SharePackage,
    private val timing: DuelTiming = DuelTiming(),
) {
    enum class Status { WAITING, SENT, SAVED, GONE }

    data class Receiver(val id: Int, val peer: Peer, val status: Status)

    enum class Problem { PERMISSION, NETWORK }

    val receivers = MutableStateFlow<List<Receiver>>(emptyList())
    val problem = MutableStateFlow<Problem?>(null)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(
        parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]) + Dispatchers.IO.limitedParallelism(1),
    )
    private val connections = mutableMapOf<Int, DuelConnection>()
    private var nextId = 1
    private var server: DuelServer? = null
    private var advert: Closeable? = null

    init {
        scope.coroutineContext.job.invokeOnCompletion { closeAll() }
    }

    fun start() {
        scope.launch {
            try {
                val s = DuelServer(0)
                server = s
                val handle = discovery.advertise(
                    s.port,
                    me.deviceName,
                    mapOf(
                        "kind" to DuelHost.KIND_SHARE,
                        "title" to pkg.lists.joinToString(", ") { it.name },
                        "n" to pkg.wordCount.toString(),
                    ),
                )
                // Stopped while the announcement was starting: take it back at once, or it stays.
                if (server !== s) {
                    runCatching { handle.close() }
                    return@launch
                }
                advert = handle
                while (true) {
                    val socket = try {
                        s.accept()
                    } catch (e: IOException) {
                        return@launch
                    }
                    scope.launch { handshake(DuelConnection(socket, scope, timing, Protocol.MAX_PEER_FRAME_BYTES)) }
                }
            } catch (e: DiscoveryException) {
                problem.value = if (e.error == DiscoveryError.PERMISSION) Problem.PERMISSION else Problem.NETWORK
            } catch (e: IOException) {
                problem.value = Problem.NETWORK
            }
        }
    }

    private suspend fun handshake(c: DuelConnection) {
        c.send(Hello(Protocol.VERSION, appVersion, me.deviceName, me.avatarId, me.badge?.name))
        val hello = withTimeoutOrNull(timing.handshakeMs) { c.incoming.receiveCatching().getOrNull() } as? Hello
            ?: return c.close(ConnectionEnd.PROTOCOL)
        if (hello.proto != Protocol.VERSION) {
            c.send(JoinRejected(RejectReason.VERSION))
            return c.close(ConnectionEnd.LEFT)
        }
        if (withTimeoutOrNull(timing.handshakeMs) { c.incoming.receiveCatching().getOrNull() } !=
            ShareAsk
        ) {
            return c.close(ConnectionEnd.PROTOCOL)
        }
        if (connections.size >= MAX_RECEIVERS) {
            c.send(JoinRejected(RejectReason.BUSY))
            return c.close(ConnectionEnd.LEFT)
        }
        val id = nextId++
        connections[id] = c
        val who = Peer(SetupValidator.deviceName(hello.deviceName), hello.avatarId, Sticker.fromName(hello.badge))
        receivers.update { it + Receiver(id, who, Status.WAITING) }
        scope.launch {
            for (m in c.incoming) if (m is ShareThanks) set(id, if (m.saved) Status.SAVED else Status.GONE)
        }
        scope.launch {
            c.ended.await()
            connections.remove(id)
            // Ended without thanks (left, or the app closed): gone, also when the words were already sent (audit L15).
            receivers.update { list ->
                list.map {
                    if (it.id == id &&
                        (it.status == Status.WAITING || it.status == Status.SENT)
                    ) {
                        it.copy(status = Status.GONE)
                    } else {
                        it
                    }
                }
            }
        }
    }

    private fun set(id: Int, status: Status) = receivers.update { list -> list.map { if (it.id == id) it.copy(status = status) else it } }

    fun send(id: Int) {
        scope.launch {
            val c = connections[id] ?: return@launch
            if (receivers.value.firstOrNull { it.id == id }?.status != Status.WAITING) return@launch
            if (c.send(ShareData(pkg))) set(id, Status.SENT)
        }
    }

    /** Sends to everyone who is waiting now. */
    fun sendAll() {
        scope.launch { receivers.value.filter { it.status == Status.WAITING }.forEach { send(it.id) } }
    }

    fun stop() {
        scope.launch { closeAll() }
    }

    private fun closeAll() {
        runCatching { advert?.close() }
        advert = null
        server?.close()
        server = null
        connections.values.forEach { it.close(ConnectionEnd.LEFT) }
        connections.clear()
    }

    companion object {
        /** A school class and then some. */
        const val MAX_RECEIVERS = 40
    }
}

/** Wi-Fi sharing, receiver side: asks one sender for its words and waits until they come. */
class ShareReceiver(
    parent: CoroutineScope,
    private val me: Peer,
    private val appVersion: String,
    private val connector: DuelConnector = DuelConnector.Tcp,
    private val timing: DuelTiming = DuelTiming(),
) {
    sealed interface State {
        data object Connecting : State

        data object Waiting : State

        data class Received(val pkg: SharePackage) : State

        data class Failed(val reason: Reason) : State
    }

    enum class Reason { NETWORK, NOT_LOCAL, VERSION, BUSY, LEFT, INVALID }

    val state = MutableStateFlow<State>(State.Connecting)
    val sender = MutableStateFlow<Peer?>(null)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(
        parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]) + Dispatchers.IO.limitedParallelism(1),
    )
    private var conn: DuelConnection? = null

    init {
        scope.coroutineContext.job.invokeOnCompletion { conn?.close(ConnectionEnd.LEFT) }
    }

    fun join(host: DuelHost) {
        sender.value = Peer(SetupValidator.deviceName(host.deviceName), 0)
        scope.launch {
            val c = try {
                DuelConnection(connector.connect(host.address, host.port, timing.connectTimeoutMs), scope, timing)
            } catch (e: NotLocalException) {
                return@launch fail(Reason.NOT_LOCAL)
            } catch (e: IOException) {
                return@launch fail(Reason.NETWORK)
            }
            conn = c
            c.send(Hello(Protocol.VERSION, appVersion, me.deviceName, me.avatarId, me.badge?.name))
            c.send(ShareAsk)
            state.value = State.Waiting
            for (m in c.incoming) {
                when (m) {
                    is Hello -> if (m.proto !=
                        Protocol.VERSION
                    ) {
                        return@launch fail(Reason.VERSION)
                    } else {
                        sender.value =
                            Peer(SetupValidator.deviceName(m.deviceName), m.avatarId, Sticker.fromName(m.badge))
                    }
                    is JoinRejected -> return@launch fail(if (m.reason == RejectReason.VERSION) Reason.VERSION else Reason.BUSY)
                    is ShareData -> {
                        val valid = ShareValidator.validate(m.pkg) ?: return@launch fail(Reason.INVALID)
                        state.value = State.Received(valid)
                        return@launch
                    }
                    else -> Unit
                }
            }
            if (state.value !is State.Received) fail(Reason.LEFT)
        }
    }

    /** Tells the sender how it went and closes. */
    fun finish(saved: Boolean) {
        scope.launch {
            conn?.send(ShareThanks(saved))
            conn?.leave()
            conn = null
        }
    }

    private fun fail(reason: Reason) {
        state.value = State.Failed(reason)
        conn?.close(ConnectionEnd.LEFT)
        conn = null
    }
}
