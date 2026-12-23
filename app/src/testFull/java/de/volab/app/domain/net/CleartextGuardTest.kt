package de.volab.app.domain.net

import com.google.common.truth.Truth.assertThat
import java.net.InetAddress
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Test

class CleartextGuardTest {
    private fun ip(s: String) = InetAddress.getByName(s)

    @Test
    fun `local addresses are recognised after dns`() {
        listOf("127.0.0.1", "10.1.2.3", "172.16.0.5", "192.168.178.20", "169.254.1.1", "::1", "fe80::1", "fd00::5")
            .forEach { assertThat(CleartextGuard.isLocal(ip(it))).isTrue() }
        listOf("8.8.8.8", "172.32.0.1", "100.64.0.1", "2001:db8::1", "1.1.1.1")
            .forEach { assertThat(CleartextGuard.isLocal(ip(it))).isFalse() }
    }

    @Test
    fun `plain http to a local server goes through`() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().code(200).body("ok").build())
            val client = OkHttpClient.Builder().addNetworkInterceptor(CleartextGuard).build()
            val code = client.newCall(Request.Builder().url("http://127.0.0.1:${server.port}/").build()).execute().use { it.code }
            assertThat(code).isEqualTo(200)
        }
    }
}
