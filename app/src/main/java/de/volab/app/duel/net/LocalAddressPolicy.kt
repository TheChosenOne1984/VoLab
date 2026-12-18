package de.volab.app.duel.net

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * The duel only talks to devices in the same local network (Addendum 02): even in the offline build, where the duel
 * needs the INTERNET permission for sockets, nothing may reach the internet. Allowed: loopback, private IPv4
 * (RFC 1918: 10/8, 172.16/12, 192.168/16), link-local (169.254/16, fe80::/10) and IPv6 unique local (fc00::/7).
 */
object LocalAddressPolicy {
    fun isLocal(address: InetAddress): Boolean = when (address) {
        is Inet4Address -> address.isLoopbackAddress || address.isSiteLocalAddress || address.isLinkLocalAddress
        is Inet6Address -> address.isLoopbackAddress || address.isLinkLocalAddress || isUniqueLocal(address)
        else -> false
    }

    private fun isUniqueLocal(address: Inet6Address): Boolean = (address.address[0].toInt() and 0xFE) == 0xFC

    fun requireLocal(address: InetAddress) {
        if (!isLocal(address)) throw NotLocalException()
    }
}

class NotLocalException : java.io.IOException("not a local network address")
