package de.volab.app.duel.net

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/**
 * Server socket for one duel. Listens on an ephemeral port (or the same port again when the guest reconnects);
 * connections from addresses outside the local network are closed right away.
 */
class DuelServer(port: Int = 0) : AutoCloseable {
    private val server = ServerSocket().apply {
        reuseAddress = true
        bind(InetSocketAddress(port), BACKLOG)
    }

    val port: Int get() = server.localPort

    /** Next connection from the local network; throws when the server is closed. */
    suspend fun accept(): Socket = runInterruptible(Dispatchers.IO) { acceptLocal() }

    private tailrec fun acceptLocal(): Socket {
        val socket = server.accept()
        if (LocalAddressPolicy.isLocal(socket.inetAddress)) return socket
        runCatching { socket.close() }
        return acceptLocal()
    }

    override fun close() = runCatching { server.close() }.let { }

    private companion object {
        const val BACKLOG = 4
    }
}

/** Opens a connection to a host in the local network; anything else is refused before a packet is sent. */
fun interface DuelConnector {
    suspend fun connect(address: InetAddress, port: Int, timeoutMs: Int): Socket

    companion object {
        val Tcp = DuelConnector { address, port, timeoutMs ->
            LocalAddressPolicy.requireLocal(address)
            runInterruptible(Dispatchers.IO) {
                Socket().apply {
                    try {
                        connect(InetSocketAddress(address, port), timeoutMs)
                    } catch (e: Exception) {
                        runCatching { close() }
                        throw e
                    }
                }
            }
        }
    }
}
