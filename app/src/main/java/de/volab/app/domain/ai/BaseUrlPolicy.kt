package de.volab.app.domain.ai

import java.net.URI

/**
 * HTTPS is required, except for local endpoints (Ollama / LM Studio at home), where plain HTTP
 * is accepted because traffic stays in the local network.
 */
object BaseUrlPolicy {
    enum class Verdict { OK_HTTPS, OK_LOCAL_HTTP, INVALID, HTTP_NOT_LOCAL }

    fun check(url: String): Verdict {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return Verdict.INVALID
        val host = uri.host?.lowercase() ?: return Verdict.INVALID
        return when (uri.scheme?.lowercase()) {
            "https" -> Verdict.OK_HTTPS
            "http" -> if (isLocalHost(host)) Verdict.OK_LOCAL_HTTP else Verdict.HTTP_NOT_LOCAL
            else -> Verdict.INVALID
        }
    }

    fun isAllowed(url: String) = check(url).let { it == Verdict.OK_HTTPS || it == Verdict.OK_LOCAL_HTTP }

    /**
     * Only the address as text. The real check is made when connecting (CleartextGuard in the full flavor): names
     * like "nas.local" must resolve to a private address there.
     */
    internal fun isLocalHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home.arpa")) return true
        if (host.startsWith("[")) return isLocalIpv6(host.removePrefix("[").removeSuffix("]"))
        // All four parts must be numbers: "192.168.0.1.evil.com" is a public name, not a local address (audit L1).
        val labels = host.split('.')
        val parts = labels.mapNotNull { it.toIntOrNull() }
        if (labels.size != 4 || parts.size != 4 || parts.any { it !in 0..255 }) return false
        return parts[0] == 127 ||
            parts[0] == 10 ||
            (parts[0] == 172 && parts[1] in 16..31) ||
            (parts[0] == 192 && parts[1] == 168)
    }

    /** ::1, link-local fe80::/10 and unique local fc00::/7, as text (no DNS). */
    private fun isLocalIpv6(host: String): Boolean {
        val h = host.lowercase()
        if (!h.contains(':') || !h.all { it.isDigit() || it in 'a'..'f' || it == ':' || it == '.' || it == '%' }) return false
        if (h == "::1") return true
        val first = h.substringBefore(':').padStart(4, '0')
        val value = first.toIntOrNull(16) ?: return false
        return (value and 0xfe00) == 0xfc00 || (value and 0xffc0) == 0xfe80
    }
}
