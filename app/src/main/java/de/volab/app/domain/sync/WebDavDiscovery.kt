package de.volab.app.domain.sync

import de.volab.app.domain.ai.BaseUrlPolicy
import java.net.URI
import java.net.URLEncoder

/**
 * Usual WebDAV addresses near an address that did not work: what a person would try by hand.
 * Only the host the user entered and `webdav.` hosts of the same domain are tried, so the guesses stay with the same
 * school or provider. The probes carry no password; the user picks a found address before it is used to log in.
 */
object WebDavDiscovery {
    private const val MAX = 8

    fun candidates(url: String, user: String): List<String> {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return emptyList()
        val scheme = uri.scheme?.lowercase() ?: return emptyList()
        val host = uri.host?.lowercase()?.trimEnd('.') ?: return emptyList()
        val port = if (uri.port > 0) ":${uri.port}" else ""
        val result = ArrayList<String>()
        if (!isIp(host) && host.contains('.')) {
            val bare = host.removePrefix("www.")
            if (!host.startsWith("webdav.")) result += "$scheme://webdav.$bare$port/"
            val labels = bare.split('.')
            // cloud.schule.de, iserv.schule.de → webdav.schule.de
            if (labels.size >= 3) result += "$scheme://webdav.${labels.drop(1).joinToString(".")}$port/"
        }
        val origin = "$scheme://$host$port"
        val name = user.trim()
        if (name.isNotEmpty()) result += "$origin/remote.php/dav/files/${URLEncoder.encode(name, "UTF-8").replace("+", "%20")}/"
        result += "$origin/remote.php/webdav/"
        result += "$origin/webdav/"
        result += "$origin/dav/"
        if (host.startsWith("webdav.")) result += "$origin/"
        val entered = normalize(url)
        return result.filter { normalize(it) != entered && BaseUrlPolicy.isAllowed(it) }.distinct().take(MAX)
    }

    private fun normalize(url: String) = url.trim().trimEnd('/').lowercase()

    private fun isIp(host: String) = host.all { it.isDigit() || it == '.' } || host.contains(':')
}
