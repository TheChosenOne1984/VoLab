package de.volab.app.data

import com.google.common.truth.Truth.assertThat
import de.volab.app.data.secure.PinHasher
import de.volab.app.data.secure.PinManager
import org.junit.Test

class PinTest {
    // Small parameters keep the test fast; production uses Argon2id with 19 MiB.
    private val hasher = PinHasher(iterations = 1, memoryKb = 1024)

    @Test
    fun `hash verifies only the right pin`() {
        val h = hasher.hash("4711")
        assertThat(hasher.verify("4711", h)).isTrue()
        assertThat(hasher.verify("4712", h)).isFalse()
        assertThat(hasher.verify("", h)).isFalse()
    }

    @Test
    fun `same pin gives different hashes (salt)`() {
        assertThat(hasher.hash("1234").contentEquals(hasher.hash("1234"))).isFalse()
    }

    @Test
    fun `corrupt hash never verifies`() {
        assertThat(hasher.verify("1234", byteArrayOf(9, 9, 9))).isFalse()
    }

    @Test
    fun `parameters are stored with the hash`() {
        val strong = PinHasher(iterations = 2, memoryKb = 2048)
        val h = strong.hash("9999")
        // A hasher with other defaults still verifies, because it reads the stored parameters.
        assertThat(hasher.verify("9999", h)).isTrue()
    }

    @Test
    fun `pin rules`() {
        assertThat(PinManager.isValidPin("1234")).isTrue()
        assertThat(PinManager.isValidPin("123")).isFalse()
        assertThat(PinManager.isValidPin("123456789")).isFalse()
        assertThat(PinManager.isValidPin("12a4")).isFalse()
    }

    @Test
    fun `backoff starts after free attempts and is capped`() {
        assertThat(PinManager.lockDurationMs(4)).isEqualTo(0)
        assertThat(PinManager.lockDurationMs(5)).isEqualTo(30_000)
        assertThat(PinManager.lockDurationMs(6)).isEqualTo(60_000)
        assertThat(PinManager.lockDurationMs(7)).isEqualTo(120_000)
        assertThat(PinManager.lockDurationMs(50)).isEqualTo(3_600_000)
    }
}
