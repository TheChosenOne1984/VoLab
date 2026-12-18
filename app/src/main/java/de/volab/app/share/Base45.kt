package de.volab.app.share

/**
 * Base45 (RFC 9285): bytes as characters of the QR code alphanumeric set, which QR stores more compactly than bytes.
 * Also used by the EU vaccination certificates for the same reason.
 */
object Base45 {
    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"
    private val INDEX = IntArray(128) { -1 }.also { a -> ALPHABET.forEachIndexed { i, c -> a[c.code] = i } }

    fun encode(bytes: ByteArray): String {
        val out = StringBuilder(bytes.size * 3 / 2 + 2)
        var i = 0
        while (i + 1 < bytes.size) {
            var n = (bytes[i].toInt() and 0xFF) * 256 + (bytes[i + 1].toInt() and 0xFF)
            repeat(3) {
                out.append(ALPHABET[n % 45])
                n /= 45
            }
            i += 2
        }
        if (i < bytes.size) {
            val n = bytes[i].toInt() and 0xFF
            out.append(ALPHABET[n % 45]).append(ALPHABET[n / 45])
        }
        return out.toString()
    }

    /** Null if [text] is not valid Base45. */
    fun decode(text: String): ByteArray? {
        if (text.length % 3 == 1) return null
        val out = java.io.ByteArrayOutputStream(text.length * 2 / 3)
        var i = 0
        while (i < text.length) {
            val chunk = minOf(3, text.length - i)
            var n = 0
            var factor = 1
            for (k in 0 until chunk) {
                val c = text[i + k].code
                val v = if (c < 128) INDEX[c] else -1
                if (v < 0) return null
                n += v * factor
                factor *= 45
            }
            if (chunk == 3) {
                if (n > 0xFFFF) return null
                out.write(n shr 8)
                out.write(n and 0xFF)
            } else {
                if (n > 0xFF) return null
                out.write(n)
            }
            i += chunk
        }
        return out.toByteArray()
    }
}
