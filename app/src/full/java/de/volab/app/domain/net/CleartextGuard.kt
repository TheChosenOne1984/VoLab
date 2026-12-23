package de.volab.app.domain.net

import java.io.IOException
import java.net.Inet6Address
import java.net.InetAddress
import okhttp3.Interceptor
import okhttp3.Response

/** Thrown before anything is sent: plain HTTP to an address outside the home network. */
class CleartextNotLocalException : IOException("http only in the local network")

/**
 * Second check for plain HTTP (audit S1/L1). Android allows cleartext for this app (network_security_config.xml), so
 * Ollama, LM Studio or a NAS at home work over http://. [de.volab.app.domain.ai.BaseUrlPolicy] only looks at the
 * address as text; this network interceptor looks at the address the connection really goes to, after DNS. A name
 * like "nas.local" that resolves to a public server, or a rebinding trick, is stopped before the request is written.
 * HTTPS is never affected.
 */
object CleartextGuard : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.isHttps) {
            val address = chain.connection()?.route()?.socketAddress?.address
            if (address == null || !isLocal(address)) throw CleartextNotLocalException()
        }
        return chain.proceed(request)
    }

    /** Loopback, private (10/8, 172.16/12, 192.168/16), link-local, and IPv6 unique local (fc00::/7). */
    fun isLocal(address: InetAddress): Boolean = address.isLoopbackAddress ||
        address.isSiteLocalAddress ||
        address.isLinkLocalAddress ||
        (address is Inet6Address && (address.address[0].toInt() and 0xfe) == 0xfc)
}
