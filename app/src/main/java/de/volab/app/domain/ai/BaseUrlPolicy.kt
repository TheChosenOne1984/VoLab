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

    internal fun isLocalHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home.arpa")) return true
        val parts = host.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4 || parts.any { it !in 0..255 }) return false
        return parts[0] == 127 ||
            parts[0] == 10 ||
            (parts[0] == 172 && parts[1] in 16..31) ||
            (parts[0] == 192 && parts[1] == 168)
    }
}
