package de.volab.app.duel.net

import de.volab.app.duel.protocol.DuelMessage
import de.volab.app.duel.protocol.FrameCodec
import de.volab.app.duel.protocol.Heartbeat
import de.volab.app.duel.protocol.Leave
import de.volab.app.duel.protocol.Protocol
import de.volab.app.duel.protocol.ProtocolException
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.Socket
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Timings of the duel connection; tests use shorter ones. */
data class DuelTiming(
    val heartbeatMs: Long = 2_000,
    /** Three missed heartbeats: the connection is lost. */
    val timeoutMs: Long = 6_000,
    /** The guest may come back this long after a lost connection. */
    val reconnectGraceMs: Long = 30_000,
    val connectTimeoutMs: Int = 5_000,
    val reconnectRetryMs: Long = 1_500,
    /** Waiting for the other side's next handshake message. */
    val handshakeMs: Long = 5_000,
    val tickMs: Long = 20,
)

enum class ConnectionEnd { LEFT, LOST, PROTOCOL }

/**
 * One TCP connection to the other device: length-prefixed JSON frames, a heartbeat every [DuelTiming.heartbeatMs]
 * and a watchdog that ends the connection when nothing arrived for [DuelTiming.timeoutMs]. Messages (without
 * heartbeats) arrive in [incoming]; [ended] completes once with the reason. Payloads are never logged.
 */
class DuelConnection(
    private val socket: Socket,
    parent: CoroutineScope,
    private val timing: DuelTiming,
    /** [Protocol.MAX_PEER_FRAME_BYTES] on the accepting side: the device that connected only sends short messages. */
    private val maxFrameBytes: Int = Protocol.MAX_FRAME_BYTES,
) {
    /** Bounded (audit M2): a peer that floods is disconnected instead of filling the memory. */
    val incoming = Channel<DuelMessage>(Protocol.MAX_QUEUED)
    val ended = CompletableDeferred<ConnectionEnd>()

    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]) + Dispatchers.IO)
    private val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
    private val sendLock = Mutex()

    @Volatile
    private var lastSeen = System.nanoTime()

    val remoteAddress get() = socket.inetAddress

    init {
        // Ending the parent (screen closed) says goodbye and closes the socket, which also ends the blocking read.
        scope.coroutineContext[Job]?.invokeOnCompletion { goodbyeAndClose() }
        socket.tcpNoDelay = true
        scope.launch { readLoop() }
        scope.launch {
            while (isActive) {
                delay(timing.heartbeatMs)
                if ((System.nanoTime() - lastSeen) / 1_000_000 > timing.timeoutMs) {
                    close(ConnectionEnd.LOST)
                } else {
                    send(Heartbeat)
                }
            }
        }
    }

    private fun readLoop() {
        val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
        try {
            while (true) {
                val message = FrameCodec.read(input, maxFrameBytes)
                lastSeen = System.nanoTime()
                when (message) {
                    Heartbeat -> Unit
                    Leave -> {
                        close(ConnectionEnd.LEFT)
                        return
                    }
                    else -> if (incoming.trySend(message).isFailure) {
                        close(ConnectionEnd.PROTOCOL)
                        return
                    }
                }
            }
        } catch (e: ProtocolException) {
            close(ConnectionEnd.PROTOCOL)
        } catch (e: IOException) {
            close(ConnectionEnd.LOST)
        }
    }

    /** False if the message could not be sent (connection gone). */
    suspend fun send(message: DuelMessage): Boolean = withContext(Dispatchers.IO) {
        if (ended.isCompleted) return@withContext false
        sendLock.withLock {
            try {
                FrameCodec.write(output, message)
                true
            } catch (e: IOException) {
                close(ConnectionEnd.LOST)
                false
            }
        }
    }

    /**
     * The screen (and with it every coroutine of the session) is gone: a last [Leave] from a scope of its own, so the
     * other side knows at once instead of waiting for the reconnect grace period (audit L14).
     */
    private fun goodbyeAndClose() {
        if (ended.isCompleted) return
        GOODBYE.launch {
            withTimeoutOrNull(LEAVE_TIMEOUT_MS) {
                runCatching { sendLock.withLock { FrameCodec.write(output, Leave) } }
            }
            close(ConnectionEnd.LEFT)
        }
    }

    /** Says goodbye to the other side, then closes. */
    suspend fun leave() {
        send(Leave)
        close(ConnectionEnd.LEFT)
    }

    fun close(reason: ConnectionEnd) {
        if (!ended.complete(reason)) return
        runCatching { socket.close() }
        incoming.close()
        scope.cancel()
    }

    /** Test hook: the network vanishes (no goodbye). */
    internal fun dropForTest() = runCatching { socket.close() }

    companion object {
        /** How long a goodbye may take before the socket is closed anyway. */
        const val LEAVE_TIMEOUT_MS = 1_000L

        private val GOODBYE = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
