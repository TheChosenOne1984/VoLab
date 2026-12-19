package de.volab.app.domain.ai

import com.google.common.truth.Truth.assertThat
import de.volab.app.data.settings.AiProfile
import de.volab.app.share.QrTransfer
import org.junit.Test

class KeyTransferTest {
    private val key = "sk-or-v1-0123456789abcdefA3F9"

    @Test
    fun roundTrip_keepsServiceAndKey() {
        KeyTransfer.profiles.forEach { p ->
            val parsed = KeyTransfer.parse(KeyTransfer.encode(p, key))!!
            assertThat(parsed.profile).isEqualTo(p)
            assertThat(parsed.key).isEqualTo(key)
        }
    }

    @Test
    fun onlyServicesThatNeedAKey() {
        assertThat(KeyTransfer.profiles).containsExactly(AiProfile.OPENROUTER, AiProfile.EUROUTER, AiProfile.OPENAI)
        assertThat(KeyTransfer.parse("VLKEY1:CUSTOM:$key")).isNull()
        assertThat(KeyTransfer.parse("VLKEY1:APP:$key")).isNull()
        assertThat(KeyTransfer.parse("VLKEY1:openrouter:$key")).isNull()
    }

    @Test
    fun rejectsBrokenOrForeignCodes() {
        listOf(
            "",
            key,
            "VLKEY1:",
            "VLKEY1:OPENROUTER",
            "VLKEY1::$key",
            "VLKEY1:OPENROUTER:short",
            "VLKEY1:OPENROUTER:has space inside",
            "VLKEY1:OPENROUTER:umlaut-äöü-12345",
            "VLKEY1:OPENROUTER:" + "a".repeat(KeyTransfer.MAX_LENGTH + 1),
            "VLKEY2:OPENROUTER:$key",
            "https://example.com/$key",
        ).forEach { assertThat(KeyTransfer.parse(it)).isNull() }
    }

    @Test
    fun keyCodesAndWordCodesStayApart() {
        val keyCode = KeyTransfer.encode(AiProfile.OPENROUTER, key)
        assertThat(QrTransfer.parse(keyCode)).isNull()
        assertThat(KeyTransfer.isKeyCode("VL1:abc:1:1:xyz")).isFalse()
        assertThat(KeyTransfer.parse("VL1:abc:1:1:xyz")).isNull()
    }

    @Test
    fun maskShowsOnlyStartAndEnd() {
        assertThat(KeyTransfer.mask(key)).isEqualTo("sk-or-…A3F9")
        assertThat(KeyTransfer.mask("abcdefghij")).isEqualTo("ab…ij")
        assertThat(KeyTransfer.parse(KeyTransfer.encode(AiProfile.OPENAI, key)).toString()).doesNotContain(key)
    }
}
