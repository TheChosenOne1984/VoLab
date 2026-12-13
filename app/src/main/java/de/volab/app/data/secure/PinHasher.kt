package de.volab.app.data.secure

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

/**
 * Argon2id PIN hashing (Bouncy Castle). Encoded format:
 * [version:1][iterations:4][memoryKb:4][parallelism:1][saltLen:1][salt][hash:32]
 * Parameters are stored with the hash so they can be raised later without breaking old PINs.
 */
class PinHasher(
    private val iterations: Int = 3,
    private val memoryKb: Int = 19 * 1024,
    private val parallelism: Int = 1,
    private val random: SecureRandom = SecureRandom(),
) {
    fun hash(pin: String): ByteArray {
        val salt = ByteArray(SALT_LEN).also(random::nextBytes)
        val hash = derive(pin, salt, iterations, memoryKb, parallelism)
        return ByteBuffer.allocate(1 + 4 + 4 + 1 + 1 + salt.size + hash.size)
            .put(VERSION)
            .putInt(iterations)
            .putInt(memoryKb)
            .put(parallelism.toByte())
            .put(salt.size.toByte())
            .put(salt)
            .put(hash)
            .array()
    }

    fun verify(pin: String, encoded: ByteArray): Boolean = runCatching {
        val buf = ByteBuffer.wrap(encoded)
        require(buf.get() == VERSION)
        val it = buf.int
        val mem = buf.int
        val par = buf.get().toInt()
        val salt = ByteArray(buf.get().toInt()).also { s -> buf.get(s) }
        val expected = ByteArray(buf.remaining()).also { h -> buf.get(h) }
        MessageDigest.isEqual(expected, derive(pin, salt, it, mem, par))
    }.getOrDefault(false)

    private fun derive(pin: String, salt: ByteArray, iterations: Int, memoryKb: Int, parallelism: Int): ByteArray {
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withIterations(iterations)
            .withMemoryAsKB(memoryKb)
            .withParallelism(parallelism)
            .withSalt(salt)
            .build()
        val out = ByteArray(HASH_LEN)
        Argon2BytesGenerator().apply { init(params) }.generateBytes(pin.toByteArray(Charsets.UTF_8), out)
        return out
    }

    private companion object {
        const val VERSION: Byte = 1
        const val SALT_LEN = 16
        const val HASH_LEN = 32
    }
}
