package de.volab.app.domain.ai

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class BaseUrlPolicyTest {
    @Test
    fun `https is always fine`() {
        assertThat(BaseUrlPolicy.check("https://openrouter.ai/api/v1")).isEqualTo(BaseUrlPolicy.Verdict.OK_HTTPS)
    }

    @Test
    fun `http only for local network`() {
        listOf(
            "http://localhost:11434/v1",
            "http://127.0.0.1:1234/v1",
            "http://192.168.1.20:11434/v1",
            "http://10.0.2.2:1234",
            "http://172.16.0.5",
            "http://nas.local/v1",
        )
            .forEach { assertThat(BaseUrlPolicy.check(it)).isEqualTo(BaseUrlPolicy.Verdict.OK_LOCAL_HTTP) }
        listOf("http://[::1]:11434/v1", "http://[fd12:3456::1]/v1", "http://[fe80::1]:8080")
            .forEach { assertThat(BaseUrlPolicy.check(it)).isEqualTo(BaseUrlPolicy.Verdict.OK_LOCAL_HTTP) }
        // Audit L1: a public name that starts like a local address is not local.
        listOf(
            "http://example.com/v1",
            "http://8.8.8.8",
            "http://172.32.0.1",
            "http://192.168.0.1.evil.com/v1",
            "http://10.0.0.1.example.org",
            "http://[2001:db8::1]/v1",
        )
            .forEach { assertThat(BaseUrlPolicy.check(it)).isEqualTo(BaseUrlPolicy.Verdict.HTTP_NOT_LOCAL) }
    }

    @Test
    fun `garbage is invalid`() {
        listOf("", "openrouter.ai", "ftp://x.y", "https://").forEach { assertThat(BaseUrlPolicy.isAllowed(it)).isFalse() }
    }
}
