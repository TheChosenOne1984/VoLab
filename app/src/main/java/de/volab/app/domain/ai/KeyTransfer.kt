package de.volab.app.domain.ai

import de.volab.app.data.settings.AiProfile

/**
 * Hands an AI key from a parent's phone to a child's device as one QR code, so nobody has to type it.
 *
 * Format: `VLKEY1:<service>:<key>`, e.g. `VLKEY1:OPENROUTER:sk-or-v1-…`. Plain text on purpose: the code is shown
 * for a short time on a screen that blocks screenshots, and a short PIN on top would add typing but little
 * protection (see DECISIONS.md "KI-Schlüssel per QR-Code"). Its own prefix keeps it apart from word codes (`VL1:`),
 * so neither scanner accepts the other's codes.
 *
 * The giving phone never reads a saved key: the parent pastes it there, and it lives only in memory while the
 * code is shown. Nothing here logs the key.
 */
object KeyTransfer {
    const val PREFIX = "VLKEY1:"
    const val MIN_LENGTH = 8
    const val MAX_LENGTH = 512

    /** Seconds the code stays on screen. */
    const val SHOW_SECONDS = 60

    /** Services whose key can be passed on: those that need one. */
    val profiles: List<AiProfile> = AiProfile.entries.filter { it.keyRequired }

    private val keyChars = Regex("^[\\x21-\\x7E]+$")

    /** A key looks usable: printable ASCII, no spaces, sensible length. */
    fun isValidKey(key: String) = key.length in MIN_LENGTH..MAX_LENGTH && keyChars.matches(key)

    fun encode(profile: AiProfile, key: String): String {
        require(profile in profiles) { "service needs no key" }
        require(isValidKey(key)) { "invalid key" }
        return "$PREFIX${profile.name}:$key"
    }

    class Parsed(val profile: AiProfile, val key: String) {
        /** Never print the key, not even by accident. */
        override fun toString() = "Parsed(${profile.name}, ${mask(key)})"
    }

    /** The key in a scanned code, or null if this is no (valid) key code. */
    fun parse(text: String): Parsed? {
        if (!text.startsWith(PREFIX)) return null
        val rest = text.removePrefix(PREFIX)
        val colon = rest.indexOf(':')
        if (colon <= 0) return null
        val profile = profiles.firstOrNull { it.name == rest.substring(0, colon) } ?: return null
        val key = rest.substring(colon + 1)
        return if (isValidKey(key)) Parsed(profile, key) else null
    }

    fun isKeyCode(text: String) = text.startsWith(PREFIX)

    /** Start and end of the key, to compare it with the key at the provider: `sk-or-…a3F9`. */
    fun mask(key: String): String = if (key.length < 16) "${key.take(2)}…${key.takeLast(2)}" else "${key.take(6)}…${key.takeLast(4)}"
}
